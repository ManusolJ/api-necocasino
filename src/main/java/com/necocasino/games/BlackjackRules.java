package com.necocasino.games;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Closer to 21 than the dealer without going over. She looks for blackjack before the player moves and stands on every
 * 17; there is no split. Each card is drawn from six decks without the ones on the table, as if shuffled every round.
 */
@Component
public class BlackjackRules implements GameRules {

    private static final int DECKS = 6;
    private static final int DEALER_STANDS_ON = 17;
    private static final int BLACKJACK_PERCENT = 250;

    private static final List<String> SUITS = List.of("S", "H", "D", "C");
    private static final List<String> RANKS =
        List.of("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K");

    private static final String HIT = "hit";
    private static final String STAND = "stand";
    private static final String DOUBLE = "double";

    private static final String BLACKJACK = "blackjack";
    private static final String WIN = "win";
    private static final String PUSH = "push";
    private static final String LOSS = "loss";

    private final RandomGenerator random;

    public BlackjackRules(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String kind() {
        return "blackjack";
    }

    @Override
    public Map<String, Object> describe() {
        return Map.of(
            "blackjackMultiplier", BigDecimal.valueOf(BLACKJACK_PERCENT, 2),
            "dealerStandsOn", DEALER_STANDS_ON);
    }

    /** While the round is open, the dealer's second card stays out. */
    @Override
    public JsonNode view(JsonNode data) {
        BlackjackHand player = readHand(data, "player");
        BlackjackHand dealer = readHand(data, "dealer");
        boolean open = data.path("outcome").isNull();

        ObjectNode view = JsonNodeFactory.instance.objectNode();
        view.set("player", toJson(player.cards()));
        view.set("dealer", toJson(open ? dealer.cards().subList(0, 1) : dealer.cards()));
        view.set("actions", toJson(open ? actions(player) : List.of()));
        view.set("outcome", data.get("outcome"));

        return view;
    }

    @Override
    public GameStep open(int entryChips, ObjectNode input) {
        refuseAnyInput(input);

        BlackjackHand player = new BlackjackHand(List.of());
        BlackjackHand dealer = new BlackjackHand(List.of());

        for (int i = 0; i < 2; i++) {
            player = player.with(draw(player, dealer));
        }

        for (int i = 0; i < 2; i++) {
            dealer = dealer.with(draw(player, dealer));
        }

        if (player.isBlackjack() || dealer.isBlackjack()) {
            return settle(player, dealer, entryChips, 0);
        }

        return goOn(player, dealer);
    }

    @Override
    public GameStep act(JsonNode data, int stakedChips, String action, ObjectNode input) {
        BlackjackHand player = readHand(data, "player");
        BlackjackHand dealer = readHand(data, "dealer");

        if (!actions(player).contains(action)) {
            throw new ApiException(ErrorCode.ACTION_NOT_ALLOWED);
        }

        refuseAnyInput(input);

        if (action.equals(STAND)) {
            return playDealer(player, dealer, stakedChips, 0);
        }

        BlackjackHand drawn = player.with(draw(player, dealer));

        if (action.equals(DOUBLE)) {
            return playDealer(drawn, dealer, stakedChips, stakedChips);
        }

        return drawn.total() < BlackjackHand.BLACKJACK
            ? goOn(drawn, dealer)
            : playDealer(drawn, dealer, stakedChips, 0);
    }

    /** A player who leaves stands. */
    @Override
    public GameStep expire(JsonNode data, int stakedChips) {
        return playDealer(readHand(data, "player"), readHand(data, "dealer"), stakedChips, 0);
    }

    private List<String> actions(BlackjackHand player) {
        return player.cards().size() == 2 ? List.of(HIT, STAND, DOUBLE) : List.of(HIT, STAND);
    }

    private GameStep goOn(BlackjackHand player, BlackjackHand dealer) {
        return new GameStep(toData(player, dealer, null), 0, null);
    }

    /** The dealer draws to 17, unless the player has already lost. */
    private GameStep playDealer(BlackjackHand player, BlackjackHand dealer, int stakedChips, int chargeChips) {
        BlackjackHand played = dealer;

        while (!player.isOver() && played.total() < DEALER_STANDS_ON) {
            played = played.with(draw(player, played));
        }

        return settle(player, played, stakedChips, chargeChips);
    }

    private GameStep settle(BlackjackHand player, BlackjackHand dealer, int stakedChips, int chargeChips) {
        String outcome = compare(player, dealer);

        return new GameStep(
            toData(player, dealer, outcome),
            chargeChips,
            prize(outcome, Math.addExact(stakedChips, chargeChips)));
    }

    private String compare(BlackjackHand player, BlackjackHand dealer) {
        if (player.isOver()) {
            return LOSS;
        }

        if (player.isBlackjack() != dealer.isBlackjack()) {
            return player.isBlackjack() ? BLACKJACK : LOSS;
        }

        if (player.total() == dealer.total()) {
            return PUSH;
        }

        return dealer.isOver() || player.total() > dealer.total() ? WIN : LOSS;
    }

    private int prize(String outcome, int stakedChips) {
        return switch (outcome) {
            case BLACKJACK -> Math.toIntExact((long) stakedChips * BLACKJACK_PERCENT / 100);
            case WIN -> Math.multiplyExact(stakedChips, 2);
            case PUSH -> stakedChips;
            default -> 0;
        };
    }

    private String draw(BlackjackHand player, BlackjackHand dealer) {
        List<String> shoe = new ArrayList<>();

        for (int deck = 0; deck < DECKS; deck++) {
            for (String suit : SUITS) {
                for (String rank : RANKS) {
                    shoe.add(rank + suit);
                }
            }
        }

        player.cards().forEach(shoe::remove);
        dealer.cards().forEach(shoe::remove);

        return shoe.get(random.nextInt(shoe.size()));
    }

    private void refuseAnyInput(ObjectNode input) {
        if (!input.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }
    }

    private ObjectNode toData(BlackjackHand player, BlackjackHand dealer, String outcome) {
        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("player", toJson(player.cards()));
        data.set("dealer", toJson(dealer.cards()));

        return data.put("outcome", outcome);
    }

    private BlackjackHand readHand(JsonNode data, String owner) {
        List<String> cards = new ArrayList<>();
        data.get(owner).forEach(card -> cards.add(card.asString()));

        return new BlackjackHand(List.copyOf(cards));
    }

    private ArrayNode toJson(List<String> texts) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        texts.forEach(array::add);

        return array;
    }
}
