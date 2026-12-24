package com.necocasino.players;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.text.Texts;

import java.util.Comparator;
import java.util.List;

/**
 * Which players a list asks for, in what order and how many; null means the parameter was absent. They are the members
 * of one guild, so this runs in memory, like the catalogue's.
 */
record PlayerQuery(
    String q,
    String sort,
    int limit
) {

    private static final Comparator<AdminPlayerSummary> BY_NAME =
        Comparator.comparing((AdminPlayerSummary player) -> Texts.fold(player.displayName()))
            .thenComparing(AdminPlayerSummary::id);

    AdminPlayerList apply(List<AdminPlayerSummary> players) {
        List<AdminPlayerSummary> found = players.stream().filter(this::matches).sorted(order()).toList();

        return new AdminPlayerList(found.stream().limit(limit).toList(), found.size());
    }

    private boolean matches(AdminPlayerSummary player) {
        String text = q == null ? "" : q.strip();

        return player.id().equals(text) || Texts.fold(player.displayName()).contains(Texts.fold(text));
    }

    private Comparator<AdminPlayerSummary> order() {
        return switch (sort) {
            case null -> BY_NAME;
            case "name" -> BY_NAME;
            case "chips" -> Comparator.comparing(AdminPlayerSummary::chips).reversed().thenComparing(BY_NAME);
            case "recent" -> Comparator.comparing(AdminPlayerSummary::lastLoginAt).reversed().thenComparing(BY_NAME);
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }
}
