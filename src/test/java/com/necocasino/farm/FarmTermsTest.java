package com.necocasino.farm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** The farm's prices, streaks and buildings, without a database. */
class FarmTermsTest {

    private static final int LONGEST_STREAK = 7;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");

    @ParameterizedTest
    @EnumSource(Recipe.class)
    void mixingPaysMoreThanSellingTheIngredients(Recipe recipe) {
        int ingredients = recipe.ingredients().stream().mapToInt(item -> item.chips(false)).sum();

        assertThat(recipe.item().chips(false)).isGreaterThan(ingredients);
    }

    @ParameterizedTest
    @EnumSource(FarmItem.class)
    void onlyTheMonsterPaysMoreOnFridays(FarmItem item) {
        int expected = item == FarmItem.MONSTER ? 160 : item.chips(false);

        assertThat(item.chips(true)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "3, 1, 4",
            "7, 1, 7",
            "5, 2, 4",
            "5, 3, 3",
            "2, 30, 1",
            "7, 3000, 1"})
    void aMissedDayLowersTheStreakInsteadOfEndingIt(int streak, int daysAgo, int expected) {
        Farm farm = new Farm(4, null, streak, TODAY.minusDays(daysAgo));

        assertThat(farm.nextStreak(TODAY, LONGEST_STREAK)).isEqualTo(expected);
    }

    @Test
    void theFirstVisitStartsTheStreak() {
        assertThat(Farm.untouched().nextStreak(TODAY, LONGEST_STREAK)).isEqualTo(1);
    }

    @Test
    void aBuildingIsAPlotOnceItsTimeHasPassed() {
        Farm building = new Farm(4, NOW, 0, null);

        assertThat(building.at(NOW.minusMillis(1))).isEqualTo(building);
        assertThat(building.at(NOW)).isEqualTo(new Farm(5, null, 0, null));
    }

    @Test
    void thereAreTwelvePlotsAndNoMore() {
        assertThat(Expansion.after(4)).isEqualTo(new Expansion(500, 2, 1));
        assertThat(Expansion.after(11)).isEqualTo(new Expansion(10_000, 12, 12));
        assertThat(Expansion.after(12)).isNull();
    }
}
