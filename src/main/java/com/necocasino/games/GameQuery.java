package com.necocasino.games;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Which games a list asks for, in what order and how many; null means the parameter was absent. The catalogue is one
 * small table, so this runs in memory, where ignoring accents needs no database extension.
 */
record GameQuery(
    String q,
    String mode,
    String players,
    String favorites,
    String featured,
    String sort,
    Integer limit
) {

    private static final Comparator<CasinoGameSummary> BY_NAME = Comparator.comparing(game -> fold(game.name()));

    List<CasinoGameSummary> apply(List<CasinoGameSummary> games) {
        return games
            .stream()
            .filter(byName().and(byMode()).and(byPlayers()))
            .filter(flag(favorites, CasinoGameSummary::liked).and(flag(featured, CasinoGameSummary::featured)))
            .sorted(order())
            .limit(limit == null ? Long.MAX_VALUE : limit)
            .toList();
    }

    private Predicate<CasinoGameSummary> byName() {
        String text = q == null ? "" : fold(q.strip());

        return game -> fold(game.name()).contains(text);
    }

    private Predicate<CasinoGameSummary> byMode() {
        return switch (mode) {
            case null -> game -> true;
            case "single" -> game -> game.players().max() == 1;
            case "multi" -> game -> game.players().max() > 1;
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    private Predicate<CasinoGameSummary> byPlayers() {
        if (players != null && !"multi".equals(mode)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        return switch (players) {
            case null -> game -> true;
            case "2" -> seats(2, 2);
            case "3-4" -> seats(3, 4);
            case "5+" -> seats(5, Integer.MAX_VALUE);
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    private Comparator<CasinoGameSummary> order() {
        return switch (sort) {
            case null -> BY_NAME;
            case "name" -> BY_NAME;
            case "newest" -> Comparator.comparing(CasinoGameSummary::addedAt).reversed().thenComparing(BY_NAME);
            case "liked" -> Comparator.comparing(CasinoGameSummary::likeCount).reversed().thenComparing(BY_NAME);
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    private static Predicate<CasinoGameSummary> seats(int min, int max) {
        return game -> game.players().min() <= max && game.players().max() >= min;
    }

    private static Predicate<CasinoGameSummary> flag(String value, Predicate<CasinoGameSummary> filter) {
        return switch (value) {
            case null -> game -> true;
            case "1" -> filter;
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    /** The text without case or accents. */
    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
