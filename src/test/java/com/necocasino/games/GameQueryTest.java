package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Which games each parameter of the catalogue keeps, and in what order. */
class GameQueryTest {

    private static final List<CasinoGameSummary> GAMES = List.of(
        game("poker", "Póker", 1, 2, 3, false, 5, false),
        game("dice", "Dados", 3, 1, 1, true, 5, true),
        game("duel", "Águila", 2, 2, 2, false, 0, false),
        game("roulette", "Ruleta", 3, 4, 20, true, 9, false));

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "-, -, -, -, -, duel dice poker roulette",
            "POKER, -, -, -, -, poker",
            "'  ', -, -, -, -, duel dice poker roulette",
            "-, single, -, -, -, dice",
            "-, multi, -, -, -, duel poker roulette",
            "-, multi, 2, -, -, duel poker",
            "-, multi, 3-4, -, -, poker roulette",
            "-, multi, 5+, -, -, roulette",
            "-, -, -, 1, -, dice",
            "-, -, -, -, 1, dice roulette"})
    void keepsTheGamesThatMatchEveryParameter(
        String q, String mode, String players, String favorites, String featured, String kinds) {
        assertThat(kinds(new GameQuery(q, mode, players, favorites, featured, null, null))).isEqualTo(kinds);
    }

    @ParameterizedTest
    @CsvSource({
            "name, duel dice poker roulette",
            "newest, dice roulette duel poker",
            "liked, roulette dice poker duel"})
    void sortsWithTiesByName(String sort, String kinds) {
        assertThat(kinds(new GameQuery(null, null, null, null, null, sort, null))).isEqualTo(kinds);
    }

    @Test
    void capsTheListAfterSortingIt() {
        assertThat(kinds(new GameQuery(null, null, null, null, null, "newest", 1))).isEqualTo("dice");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "both, -, -, -",
            "multi, 7, -, -",
            "-, 2, -, -",
            "single, 2, -, -",
            "-, -, true, -",
            "-, -, -, oldest"})
    void refusesAnyOtherValue(String mode, String players, String flag, String sort) {
        GameQuery query = new GameQuery(null, mode, players, flag, null, sort, null);

        assertThatThrownBy(() -> query.apply(GAMES))
            .isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.INVALID_QUERY));
    }

    private String kinds(GameQuery query) {
        return String.join(" ", query.apply(GAMES).stream().map(CasinoGameSummary::kind).toList());
    }

    private static CasinoGameSummary game(
        String kind, String name, int day, int min, int max, boolean featured, int likes, boolean liked) {
        return new CasinoGameSummary(
            kind,
            name,
            "",
            "chance",
            Instant.EPOCH.plusSeconds(day),
            new CasinoGameSummary.Players(min, max),
            "medium",
            featured,
            likes,
            liked);
    }
}
