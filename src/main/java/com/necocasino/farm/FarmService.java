package com.necocasino.farm;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.history.LedgerKind;
import com.necocasino.history.LedgerRepository;
import com.necocasino.idempotency.IdempotencyService;
import com.necocasino.wallet.CashOutWindow;
import com.necocasino.wallet.ChipRepository;
import com.necocasino.wallet.ExchangeProperties;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Neco-Arc's farm: players plant, wait, harvest, mix and sell her the result for chips. Nothing runs in the background:
 * a crop or a building is done once its time has passed. Its day is the exchange's, midnight to midnight.
 */
@Service
public class FarmService {

    /** A harvest gives two when this many coins in a row land on heads: one out of eight. */
    private static final int HEADS_FOR_A_DOUBLE = 3;

    private final Clock clock;
    private final RandomGenerator random;
    private final ChipRepository chipRepository;
    private final FarmProperties farmProperties;
    private final FarmRepository farmRepository;
    private final LedgerRepository ledgerRepository;
    private final IdempotencyService idempotencyService;
    private final ExchangeProperties exchangeProperties;

    public FarmService(
        Clock clock,
        RandomGenerator random,
        ChipRepository chipRepository,
        FarmProperties farmProperties,
        FarmRepository farmRepository,
        LedgerRepository ledgerRepository,
        IdempotencyService idempotencyService,
        ExchangeProperties exchangeProperties) {
        this.clock = clock;
        this.random = random;
        this.chipRepository = chipRepository;
        this.farmProperties = farmProperties;
        this.farmRepository = farmRepository;
        this.ledgerRepository = ledgerRepository;
        this.idempotencyService = idempotencyService;
        this.exchangeProperties = exchangeProperties;
    }

    /** Read from one snapshot, so a write that lands meanwhile is either all in or all out. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CasinoFarm getFarm(String userId) {
        return describe(userId, now());
    }

    /** Clocks in, once a day: chips and bricks, more of them the longer the streak. */
    @Transactional
    public FarmResponse visit(String userId, UUID key) {
        return write(userId, key, "farm_visit", turn -> {
            LocalDate today = today(turn.now());

            if (turn.farm().isVisitedOn(today)) {
                throw new ApiException(ErrorCode.FARM_ALREADY_VISITED);
            }

            List<Integer> pay = farmProperties.visitChips();
            int streak = turn.farm().nextStreak(today, pay.size());
            int bricks = farmProperties.visitBricks();

            farmRepository.save(userId, new Farm(turn.farm().plots(), turn.farm().buildingEndsAt(), streak, today));
            farmRepository.addItem(userId, FarmItem.BRICK, bricks);

            return new Outcome(
                pay(userId, LedgerKind.FARM_VISIT, pay.get(streak - 1), turn.now()),
                Map.of(FarmItem.BRICK, bricks),
                List.of());
        });
    }

    /** Plants in the plots that are empty; it is refused only when none is. */
    @Transactional
    public FarmResponse plant(String userId, UUID key, String code, List<Integer> plots) {
        return write(userId, key, "farm_plant:" + code + ":" + plots, turn -> {
            Crop crop = Crop.of(code);

            if (turn.farm().plots() < crop.minPlots()) {
                throw new ApiException(ErrorCode.CROP_LOCKED);
            }

            if (plots.stream().anyMatch(plot -> plot < 1 || plot > turn.farm().plots())) {
                throw new ApiException(ErrorCode.INVALID_INPUT);
            }

            long planted = plots
                .stream()
                .distinct()
                .filter(plot -> farmRepository.plant(
                    userId,
                    new PlantedCrop(plot, code, turn.now(), turn.now().plus(crop.growth()))))
                .count();

            if (planted == 0) {
                throw new ApiException(ErrorCode.PLOT_NOT_EMPTY);
            }

            return Outcome.nothing();
        });
    }

    /** Harvests the plots that are ready; it is refused only when none is. */
    @Transactional
    public FarmResponse harvest(String userId, UUID key, List<Integer> plots) {
        return write(userId, key, "farm_harvest:" + plots, turn -> {
            List<PlantedCrop> harvested = farmRepository.harvest(userId, plots, turn.now());

            if (harvested.isEmpty()) {
                throw new ApiException(ErrorCode.CROP_NOT_READY);
            }

            Map<FarmItem, Integer> gained = new TreeMap<>();
            List<Integer> doubled = new ArrayList<>();

            for (PlantedCrop planted : harvested) {
                boolean isDouble = isLucky();
                gained.merge(FarmItem.of(planted.crop()), isDouble ? 2 : 1, Integer::sum);

                if (isDouble) {
                    doubled.add(planted.plot());
                }
            }

            gained.forEach((item, amount) -> farmRepository.addItem(userId, item, amount));

            return new Outcome(0, gained, doubled.stream().sorted().toList());
        });
    }

    @Transactional
    public FarmResponse mix(String userId, UUID key, String code, int amount) {
        return write(userId, key, "farm_mix:" + code + ":" + amount, turn -> {
            Recipe recipe = Recipe.of(code);

            for (FarmItem ingredient : recipe.ingredients()) {
                take(userId, ingredient, amount);
            }

            farmRepository.addItem(userId, recipe.item(), amount);

            return new Outcome(0, Map.of(recipe.item(), amount), List.of());
        });
    }

    /** Sells to Neco-Arc, who stops buying once the farm has made the most it can in a day. */
    @Transactional
    public FarmResponse sell(String userId, UUID key, String code, int amount) {
        return write(userId, key, "farm_sell:" + code + ":" + amount, turn -> {
            FarmItem item = FarmItem.of(code);
            int chips = item.chips(isFriday(turn.now())) * amount;

            take(userId, item, amount);

            if (chips > remainingChips(userId, window(turn.now()))) {
                throw new ApiException(ErrorCode.FARM_LIMIT_REACHED);
            }

            return new Outcome(pay(userId, LedgerKind.FARM_SALE, chips, turn.now()), Map.of(), List.of());
        });
    }

    /** Pays for the next plot, which is there once Neco-Arc feels like building it. */
    @Transactional
    public FarmResponse build(String userId, UUID key) {
        return write(userId, key, "farm_build", turn -> {
            Farm farm = turn.farm();
            Expansion expansion = Expansion.after(farm.plots());

            if (farm.buildingEndsAt() != null) {
                throw new ApiException(ErrorCode.ALREADY_BUILDING);
            }

            if (expansion == null) {
                throw new ApiException(ErrorCode.FARM_FULL);
            }

            take(userId, FarmItem.BRICK, expansion.bricks());

            if (!chipRepository.debit(userId, expansion.chips())) {
                throw new ApiException(ErrorCode.INSUFFICIENT_CHIPS);
            }

            ledgerRepository.recordFarm(userId, LedgerKind.FARM_BUILD, -expansion.chips(), turn.now());
            farmRepository.save(
                userId,
                new Farm(
                    farm.plots(),
                    turn.now().plus(expansion.duration()),
                    farm.visitStreak(),
                    farm.lastVisitOn()));

            return new Outcome(-expansion.chips(), Map.of(), List.of());
        });
    }

    private FarmResponse write(String userId, UUID key, String request, Function<Turn, Outcome> change) {
        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, request, FarmResponse.class, () -> {
            Instant now = now();
            farmRepository.create(userId, now);

            Farm farm = farmRepository.find(userId).orElseThrow().at(now);
            farmRepository.save(userId, farm);

            Outcome outcome = change.apply(new Turn(now, farm));

            return new FarmResponse(
                describe(userId, now),
                chipRepository.find(userId),
                outcome.chipsDelta(),
                outcome.gained()
                    .entrySet()
                    .stream()
                    .map(gain -> new ItemAmount(gain.getKey().code(), gain.getValue()))
                    .toList(),
                outcome.doubled());
        });
    }

    private int pay(String userId, LedgerKind kind, int chips, Instant now) {
        if (!chipRepository.credit(userId, chips)) {
            throw new ApiException(ErrorCode.INVALID_AMOUNT);
        }

        ledgerRepository.recordFarm(userId, kind, chips, now);

        return chips;
    }

    private void take(String userId, FarmItem item, int amount) {
        if (!farmRepository.takeItem(userId, item, amount)) {
            throw new ApiException(ErrorCode.NOT_ENOUGH_ITEMS);
        }
    }

    private boolean isLucky() {
        return IntStream.range(0, HEADS_FOR_A_DOUBLE).allMatch(coin -> random.nextBoolean());
    }

    private int remainingChips(String userId, CashOutWindow window) {
        int earned = ledgerRepository.sumFarmedChips(userId, window.startsAt());

        return Math.max(0, farmProperties.dailyLimitChips() - earned);
    }

    private CasinoFarm describe(String userId, Instant now) {
        Farm farm = farmRepository.find(userId).orElseGet(Farm::untouched).at(now);
        Map<String, Integer> items = farmRepository.findItems(userId);
        Map<Integer, PlantedCrop> crops = farmRepository
            .findCrops(userId)
            .stream()
            .collect(Collectors.toMap(PlantedCrop::plot, Function.identity()));

        CashOutWindow window = window(now);
        boolean friday = isFriday(now);

        return new CasinoFarm(
            now,
            friday,
            IntStream.rangeClosed(1, farm.plots()).mapToObj(plot -> describe(plot, crops.get(plot))).toList(),
            Arrays
                .stream(Crop.values())
                .map(crop -> new CasinoFarm.CropTerms(crop.item(), crop.growth().toMinutes(), crop.minPlots()))
                .toList(),
            Arrays
                .stream(FarmItem.values())
                .map(item -> new CasinoFarm.ItemTerms(
                    item,
                    items.getOrDefault(item.code(), 0),
                    item.chips(friday)))
                .toList(),
            Arrays
                .stream(Recipe.values())
                .map(recipe -> new CasinoFarm.RecipeTerms(recipe.item(), recipe.ingredients()))
                .toList(),
            Expansion.after(farm.plots()),
            farm.buildingEndsAt(),
            describeVisit(farm, today(now)),
            new CasinoFarm.Market(
                farmProperties.dailyLimitChips(),
                remainingChips(userId, window),
                window.resetsAt()));
    }

    private CasinoFarm.Plot describe(int plot, PlantedCrop planted) {
        return planted == null
            ? new CasinoFarm.Plot(plot, null, null, null)
            : new CasinoFarm.Plot(plot, planted.crop(), planted.plantedAt(), planted.readyAt());
    }

    private CasinoFarm.Visit describeVisit(Farm farm, LocalDate today) {
        List<Integer> pay = farmProperties.visitChips();
        boolean isVisited = farm.isVisitedOn(today);

        return new CasinoFarm.Visit(
            !isVisited,
            isVisited ? farm.visitStreak() : farm.nextStreak(today, pay.size()),
            farmProperties.visitBricks(),
            pay);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private CashOutWindow window(Instant now) {
        return CashOutWindow.at(now, exchangeProperties.timeZone());
    }

    private LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, exchangeProperties.timeZone());
    }

    private boolean isFriday(Instant now) {
        return today(now).getDayOfWeek() == DayOfWeek.FRIDAY;
    }

    /** One write: when it happens, and the farm it finds. */
    private record Turn(
        Instant now,
        Farm farm
    ) {
    }

    /** What a write gave. */
    private record Outcome(
        int chipsDelta,
        Map<FarmItem, Integer> gained,
        List<Integer> doubled
    ) {

        static Outcome nothing() {
            return new Outcome(0, Map.of(), List.of());
        }
    }
}
