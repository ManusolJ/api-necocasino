package com.necocasino.tables;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.necocasino.IntegrationTest;
import com.necocasino.Race;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.rounds.CasinoRound;
import com.necocasino.rounds.RoundResponse;
import com.necocasino.rounds.RoundService;
import com.necocasino.rounds.RoundSweep;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Several players at one table: who sits where, and that every chip they put in goes to someone. */
@IntegrationTest
class TableTest {

    private static final String LAST_STANDING = "last_standing";
    private static final String HORSE_RACE = "horse_race";
    private static final String LASER_DUEL = "laser_duel";
    private static final int CHIPS = 5000;
    private static final ObjectNode NOTHING = JsonNodeFactory.instance.objectNode();

    @Autowired
    private JdbcClient db;

    @Autowired
    private RoundSweep roundSweep;

    @Autowired
    private RoundService roundService;

    @Autowired
    private TableRepository tableRepository;

    @Autowired
    private TransactionTemplate transactions;

    private List<String> players;

    @BeforeEach
    void setUp() {
        // Whoever another test left waiting would play in this one.
        db.sql("UPDATE casino_tables SET started = TRUE").update();
        addGame(LAST_STANDING);
        addGame(HORSE_RACE);
        addGame(LASER_DUEL);
        players = IntStream.range(0, 8).mapToObj(i -> addPlayer("P" + i)).toList();
    }

    @Test
    void seatsWhoeverPlaysForTheSameEntryTogether() {
        CasinoRound first = open(0, 100).round();
        CasinoRound second = open(1, 100).round();
        CasinoRound dearer = open(2, 1000).round();

        assertThat(names(second)).containsExactly("P0", "P1");
        assertThat(second.view().get("you").asInt()).isEqualTo(1);
        assertThat(names(dearer)).containsExactly("P2");
        assertThat(names(waitFor(0, first))).containsExactly("P0", "P1");
        assertThat(waitFor(0, first).view().get("secondsLeft").asDouble()).isBetween(1.0, 20.0);
    }

    @Test
    void fillsOneTableHoweverManyComeAtOnce() throws Exception {
        AtomicInteger next = new AtomicInteger();

        assertThat(Race.run(8, () -> open(next.getAndIncrement(), 100))).isEqualTo(8);

        assertThat(
            db.sql("SELECT count(DISTINCT table_id) FROM casino_rounds WHERE user_id IN (:players)")
                .param("players", players)
                .query(Integer.class)
                .single())
            .isEqualTo(1);
        assertThat(findOpen(0).view().get("phase").asString()).isEqualTo("picking");
        assertThat(findOpen(0).view().get("potChips").asInt()).isEqualTo(780);
    }

    @Test
    void givesTheEntryBackToWhoeverLeavesBeforeTheStart() {
        CasinoRound first = open(0, 100).round();
        open(1, 100);

        RoundResponse left = act(0, first, "leave", NOTHING);

        assertThat(left.round().state()).isEqualTo("settled");
        assertThat(left.round().prizeChips()).isEqualTo(100);
        assertThat(left.round().view().get("phase").asString()).isEqualTo("left");
        assertThat(left.chips()).isEqualTo(CHIPS);
        assertThat(ledger(0)).containsExactly("round_charge", "round_refund");
        assertThat(state(first)).as("it isn't a game played").isEqualTo("voided");
        assertThat(names(findOpen(1))).containsExactly("P1");
        assertThat(findOpen(1).view().get("secondsLeft").isNull()).isTrue();
    }

    @Test
    void doesNotLetAnyoneLeaveWithTheirEntryOnceItHasStarted() {
        CasinoRound first = open(0, LASER_DUEL, 1000).round();
        open(1, LASER_DUEL, 1000);

        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> act(0, first, "leave", NOTHING));
        assertThat(chips(0)).isEqualTo(CHIPS - 1000);
    }

    @Test
    void takesTheSeatOfWhoeverStopsAsking() {
        CasinoRound gone = open(0, 100).round();
        CasinoRound here = open(1, 100).round();
        letExpire(gone);
        letTableBeDue(here);

        assertThat(names(waitFor(1, here))).as("it doesn't start with them").containsExactly("P1");

        roundSweep.settleExpired();
        assertThat(chips(0)).isEqualTo(CHIPS);
        assertThat(state(gone)).isEqualTo("voided");
    }

    @Test
    void writesNothingToAnswerThatNothingHasHappened() {
        CasinoRound round = open(0, 100).round();
        String before = versions(round);

        CasinoRound after = waitFor(0, round);

        assertThat(versions(round)).isEqualTo(before);
        assertThat(after.seq()).isZero();
        assertThat(after.state()).isEqualTo("open");
    }

    @Test
    void givesMoreTimeToWhoeverKeepsAsking() {
        CasinoRound round = open(0, 100).round();
        db.sql("UPDATE casino_rounds SET expires_at = now() + interval '3 seconds' WHERE id = ?")
            .param(round.id())
            .update();

        assertThat(waitFor(0, round).expiresAt()).isAfter(round.openedAt().plusSeconds(10));
    }

    @Test
    void answersAWaitWithTheRoundAsItEnded() {
        CasinoRound round = open(0, 100).round();
        act(0, round, "leave", NOTHING);

        assertThat(waitFor(0, round).view().get("phase").asString()).isEqualTo("left");
        assertThat(chips(0)).isEqualTo(CHIPS);
    }

    @Test
    void keepsEveryPickMadeAtTheSameTime() throws Exception {
        for (int i = 0; i < 8; i++) {
            open(i, 100);
        }

        AtomicInteger next = new AtomicInteger();
        Race.run(8, () -> pickAnything(next.getAndIncrement()));

        assertThat(
            db.sql("SELECT (data ->> 'turn')::int FROM casino_tables ORDER BY id DESC LIMIT 1")
                .query(Integer.class)
                .single())
            .as("it is played once the eight have picked").isEqualTo(1);
    }

    /** Everyone picks and asks at the same time, some leave the page, and the sweep runs meanwhile. */
    @Test
    void paysThePotOnceHoweverManyPlayAtOnce() throws Exception {
        for (int i = 0; i < 8; i++) {
            open(i, 1000);
        }

        for (int tries = 0; tries < 60 && openRounds() > 0; tries++) {
            AtomicInteger next = new AtomicInteger();

            Race.run(12, () -> {
                int player = next.getAndIncrement();

                if (player >= 8) {
                    roundSweep.settleExpired();
                } else if (player < 6) {
                    pickAnything(player);
                }
            });
            db.sql("UPDATE casino_tables SET due_at = now() - interval '1 second' WHERE due_at IS NOT NULL").update();
            db.sql("UPDATE casino_rounds SET expires_at = now() WHERE state = 'open' AND user_id IN (:gone)")
                .param("gone", players.subList(6, 8))
                .update();
        }

        assertThat(openRounds()).isZero();
        int left = IntStream.range(0, 8).map(this::chips).sum();
        // The pot is 7800 of the 8000, and splitting it can lose a few.
        assertThat(8 * CHIPS - left).isBetween(200, 207);
    }

    @Test
    void duelsFromTheFirstSeatToThePot() {
        CasinoRound first = open(0, LASER_DUEL, 1000).round();
        assertThat(first.view().get("phase").asString()).isEqualTo("waiting");
        CasinoRound second = open(1, LASER_DUEL, 1000).round();
        assertThat(second.view().get("phase").asString()).isEqualTo("picking");

        act(1, second, "pick", move("charge"));
        RoundResponse hit = act(0, waitFor(0, first), "pick", move("shoot"));

        assertThat(hit.round().prizeChips()).isEqualTo(1950);
        assertThat(hit.chips()).isEqualTo(CHIPS + 950);
        assertThat(waitFor(1, second).prizeChips()).isZero();
        assertThat(chips(1)).isEqualTo(CHIPS - 1000);
    }

    @Test
    void keepsARoomOpenHoweverLongItsHostWaits() {
        CasinoRound host = openRoom(0, 1000);
        db.sql("UPDATE casino_tables SET created_at = now() - interval '3 hours'").update();

        assertThat(names(join(1, code(host)))).containsExactly("P0", "P1");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1000, 0, 99})
    void refusesARoomBelowTheEntryOfTheGame(int entryChips) {
        assertRefused(ErrorCode.ENTRY_OUT_OF_RANGE, () -> openRoom(0, entryChips));
    }

    @Test
    void givesTheBetBackToWhoeverMovesAfterLosingTheSeat() {
        CasinoRound gone = act(0, openRoom(0, 1000), "bet", horse(1)).round();
        letExpire(gone);
        join(1, code(gone));

        assertThat(act(0, gone, "bet", horse(2)).round().prizeChips()).isEqualTo(1000);
        assertThat(chips(0)).isEqualTo(CHIPS);
    }

    @Test
    void refusesToFinishARaceThatHasNotStarted() {
        CasinoRound host = act(0, openRoom(0, 1000), "bet", horse(1)).round();

        assertRefused(ErrorCode.ACTION_NOT_ALLOWED, () -> act(0, host, "finish", NOTHING));
    }

    @Test
    void racesInARoomFromTheCodeToThePot() {
        CasinoRound host = openRoom(0, 1000);
        String code = host.view().get("code").asString();
        CasinoRound friend = join(1, code);

        assertThat(code).matches("[0-9]{5}");
        assertThat(chips(0) + chips(1)).as("coming in is free").isEqualTo(2 * CHIPS);
        assertThat(friend.view().get("entryChips").asInt()).isEqualTo(1000);

        CasinoRound hostBet = act(0, host, "bet", horse(1)).round();
        assertThat(hostBet.stakedChips()).isEqualTo(1000);
        CasinoRound friendBet = act(1, friend, "bet", horse(4)).round();
        CasinoRound started = act(0, hostBet, "start", NOTHING).round();
        CasinoRound seen = waitFor(1, friendBet);

        assertThat(started.state()).isEqualTo("open");
        assertThat(started.prizeChips()).isNull();
        assertThat(seen.view().get("race")).isEqualTo(started.view().get("race"));
        assertThat(chips(0) + chips(1)).as("nobody is paid before they have seen it").isEqualTo(2 * CHIPS - 2000);

        CasinoRound hostEnd = act(0, started, "finish", NOTHING).round();
        CasinoRound friendEnd = act(1, seen, "finish", NOTHING).round();

        assertThat(List.of(hostEnd.prizeChips(), friendEnd.prizeChips())).containsExactlyInAnyOrder(1950, 0);
        assertThat(chips(0) + chips(1)).isEqualTo(2 * CHIPS - 50);
        assertThat(hostEnd.view().get("phase").asString()).isEqualTo("over");
    }

    @Test
    void paysWhoeverLeavesDuringTheRace() {
        CasinoRound host = act(0, openRoom(0, 1000), "bet", horse(1)).round();
        CasinoRound friend = act(1, join(1, code(host)), "bet", horse(4)).round();
        act(0, host, "start", NOTHING);
        letExpire(host);
        letExpire(friend);

        roundSweep.settleExpired();

        assertThat(chips(0) + chips(1)).isEqualTo(2 * CHIPS - 50);
        assertThat(state(host)).isEqualTo("settled");
    }

    @Test
    void leavesOutWhoeverHasNotBetWithoutCostingThemAnything() {
        CasinoRound host = act(0, openRoom(0, 1000), "bet", horse(1)).round();
        act(1, join(1, code(host)), "bet", horse(4));
        CasinoRound late = join(2, code(host));
        act(0, host, "start", NOTHING);

        CasinoRound out = waitFor(2, late);

        assertThat(out.view().get("phase").asString()).isEqualTo("left");
        assertThat(out.prizeChips()).isZero();
        assertThat(ledger(2)).isEmpty();
    }

    @Test
    void refusesABetWithoutTheChipsForItAndKeepsTheSeat() {
        CasinoRound host = openRoom(0, 1000);
        CasinoRound friend = join(1, code(host));
        db.sql("UPDATE casino_players SET chips = 999 WHERE user_id = ?").param(players.get(1)).update();

        assertRefused(ErrorCode.INSUFFICIENT_CHIPS, () -> act(1, friend, "bet", horse(1)));

        assertThat(waitFor(1, friend).view().get("players").get(1).get("horse").isNull()).isTrue();
        assertThat(chips(1)).isEqualTo(999);
    }

    @Test
    void letsIntoARoomOnlyWithItsCodeAndWhileThereIsASeat() {
        CasinoRound host = openRoom(0, 1000);
        String code = code(host);
        String other = code.equals("00000") ? "11111" : "00000";

        assertRefused(ErrorCode.ROOM_NOT_FOUND, () -> join(1, other));

        for (int i = 1; i < 6; i++) {
            join(i, code);
        }

        assertRefused(ErrorCode.ROOM_FULL, () -> join(6, code));
    }

    @Test
    void passesTheRoomOnWhenTheHostLeaves() {
        CasinoRound host = openRoom(0, 1000);
        CasinoRound friend = join(1, code(host));
        act(0, host, "leave", NOTHING);

        assertThat(waitFor(1, friend).view().get("you").asInt()).isZero();
        assertThat(names(join(0, code(host)))).containsExactly("P1", "P0");
    }

    @Test
    void opensTheSameRoomAgainForTheOnesWhoRaced() {
        CasinoRound host = act(0, openRoom(0, 1000), "bet", horse(1)).round();
        String code = code(host);
        CasinoRound friend = act(1, join(1, code), "bet", horse(4)).round();
        CasinoRound started = act(0, host, "start", NOTHING).round();
        act(0, started, "finish", NOTHING);

        assertRefused(ErrorCode.ROOM_NOT_FOUND, () -> join(2, code));
        CasinoRound again = join(0, code);
        act(1, waitFor(1, friend), "finish", NOTHING);

        assertThat(names(join(1, code))).containsExactly("P0", "P1");
        assertThat(again.view().get("entryChips").asInt()).isEqualTo(1000);
        assertThat(again.view().get("code").asString()).isEqualTo(code);
        assertThat(again.view().get("race").isNull()).isTrue();
    }

    @Test
    void forgetsOldTablesOnceNobodyIsPlaying() {
        CasinoRound over = open(0, 100).round();
        act(0, over, "leave", NOTHING);
        CasinoRound open = openRoom(1, 100);
        db.sql("UPDATE casino_tables SET created_at = now() - interval '2 days'").update();

        tableRepository.pruneOlderThanADay();

        assertThat(tables(over)).isZero();
        assertThat(tables(open)).isEqualTo(1);
        assertThat(waitFor(0, over).view().get("phase").asString()).isEqualTo("left");
    }

    @Test
    void neverForgetsATableSomeoneIsSittingDownAt() {
        act(0, open(0, 100).round(), "leave", NOTHING);
        db.sql("UPDATE casino_tables SET created_at = now() - interval '2 days'").update();
        CasinoRound seated;

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            seated = transactions.execute(status -> {
                CasinoRound round = open(1, 100).round();
                executor.submit(tableRepository::pruneOlderThanADay);
                await().until(this::someoneWaitsForALock);

                return round;
            });
        }

        assertThat(tables(seated)).isEqualTo(1);
        assertThat(act(1, seated, "leave", NOTHING).chips()).isEqualTo(CHIPS);
    }

    private boolean someoneWaitsForALock() {
        return db.sql("SELECT EXISTS (SELECT FROM pg_locks WHERE NOT granted)").query(Boolean.class).single();
    }

    private void pickAnything(int player) {
        CasinoRound round = findOpen(player);

        if (round == null) {
            return;
        }

        JsonNode view = round.view();
        ObjectNode pick = JsonNodeFactory.instance.objectNode();
        pick.set("tile", view.get("tiles").get(player % view.get("tiles").size()));
        pick.set("turn", view.get("turn"));
        act(player, round, "pick", pick);
        waitFor(player, round);
    }

    private RoundResponse open(int player, int entryChips) {
        return open(player, LAST_STANDING, entryChips);
    }

    private RoundResponse open(int player, String game, int entryChips) {
        return roundService.open(players.get(player), UUID.randomUUID(), game, entryChips, NOTHING);
    }

    private ObjectNode move(String move) {
        return JsonNodeFactory.instance.objectNode().put("move", move).put("turn", 0);
    }

    private CasinoRound openRoom(int player, int entryChips) {
        ObjectNode input = JsonNodeFactory.instance.objectNode().put("room", "new").put("map", "zigzag");

        return roundService
            .open(players.get(player), UUID.randomUUID(), HORSE_RACE, entryChips, input)
            .round();
    }

    private CasinoRound join(int player, String code) {
        ObjectNode input = JsonNodeFactory.instance.objectNode().put("room", code);

        return roundService.open(players.get(player), UUID.randomUUID(), HORSE_RACE, 0, input).round();
    }

    private RoundResponse act(int player, CasinoRound round, String action, ObjectNode input) {
        return roundService.act(players.get(player), UUID.randomUUID(), round.id(), round.seq(), action, input);
    }

    /** As RoundController does it. */
    private CasinoRound waitFor(int player, CasinoRound round) {
        String userId = players.get(player);

        return roundService.glance(userId, round.id(), NOTHING)
            .orElseGet(() -> roundService.catchUp(userId, round.id(), NOTHING))
            .round();
    }

    private CasinoRound findOpen(int player) {
        return roundService.findOpen(players.get(player), LAST_STANDING).round();
    }

    private ObjectNode horse(int horse) {
        return JsonNodeFactory.instance.objectNode().put("horse", horse);
    }

    private String code(CasinoRound round) {
        return round.view().get("code").asString();
    }

    private List<String> names(CasinoRound round) {
        return round.view().get("players").valueStream().map(player -> player.get("name").asString()).toList();
    }

    private void letExpire(CasinoRound round) {
        db.sql("UPDATE casino_rounds SET expires_at = opened_at WHERE id = ?").param(round.id()).update();
    }

    private void letTableBeDue(CasinoRound round) {
        db.sql(
            "UPDATE casino_tables SET due_at = created_at WHERE id = (SELECT table_id FROM casino_rounds WHERE id = ?)")
            .param(round.id())
            .update();
    }

    private int openRounds() {
        return db
            .sql("SELECT count(*) FROM casino_rounds WHERE state = 'open' AND user_id IN (:players)")
            .param("players", players)
            .query(Integer.class)
            .single();
    }

    private int tables(CasinoRound round) {
        return db
            .sql("SELECT count(table_id) FROM casino_rounds WHERE id = ?")
            .param(round.id())
            .query(Integer.class)
            .single();
    }

    private String state(CasinoRound round) {
        return db.sql("SELECT state FROM casino_rounds WHERE id = ?").param(round.id()).query(String.class).single();
    }

    /** It changes with every write to the round, its table or the kept answers. */
    private String versions(CasinoRound round) {
        return db
            .sql(
                """
                    SELECT concat(r.xmin, ' ', t.xmin, ' ',
                        (SELECT count(*) FROM casino_idempotency_keys k WHERE k.user_id = r.user_id))
                    FROM casino_rounds r JOIN casino_tables t ON t.id = r.table_id
                    WHERE r.id = ?
                    """)
            .param(round.id())
            .query(String.class)
            .single();
    }

    private List<String> ledger(int player) {
        return db
            .sql("SELECT kind FROM casino_ledger WHERE user_id = ? ORDER BY id")
            .param(players.get(player))
            .query(String.class)
            .list();
    }

    private int chips(int player) {
        return db
            .sql("SELECT chips FROM casino_players WHERE user_id = ?")
            .param(players.get(player))
            .query(Integer.class)
            .single();
    }

    private void addGame(String kind) {
        db.sql(
            """
                INSERT INTO casino_games
                VALUES (?, 'Un juego', '', '', 'chance', 'medium', 2, 8, 100, 50000, false, now())
                ON CONFLICT DO NOTHING
                """)
            .param(kind)
            .update();
    }

    private String addPlayer(String name) {
        String userId = UUID.randomUUID().toString();
        db.sql(
            """
                INSERT INTO casino_players (user_id, display_name, avatar_url, chips, created_at, profile_updated_at)
                VALUES (?, ?, '', ?, now(), now())
                """)
            .params(userId, name, CHIPS)
            .update();

        return userId;
    }

    private void assertRefused(ErrorCode code, Runnable move) {
        assertThatThrownBy(move::run)
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
    }
}
