package com.necocasino.games;

import java.util.ArrayList;
import java.util.List;

/** Cards on the table, each its rank and its suit, such as "10H". */
record BlackjackHand(
    List<String> cards
) {

    static final int BLACKJACK = 21;

    private static final int ACE_BONUS = 10;

    /** What the cards add up to: aces are 11, or 1 when 11 is too much. */
    int total() {
        int low = cards.stream().mapToInt(BlackjackHand::lowValue).sum();
        boolean hasAce = cards.stream().anyMatch(card -> rank(card).equals("A"));

        return hasAce && low + ACE_BONUS <= BLACKJACK ? low + ACE_BONUS : low;
    }

    /** The best hand: 21 with the first two cards. */
    boolean isBlackjack() {
        return cards.size() == 2 && total() == BLACKJACK;
    }

    boolean isOver() {
        return total() > BLACKJACK;
    }

    BlackjackHand with(String card) {
        List<String> more = new ArrayList<>(cards);
        more.add(card);

        return new BlackjackHand(List.copyOf(more));
    }

    private static int lowValue(String card) {
        return switch (rank(card)) {
            case "A" -> 1;
            case "J", "Q", "K" -> 10;
            default -> Integer.parseInt(rank(card));
        };
    }

    private static String rank(String card) {
        return card.substring(0, card.length() - 1);
    }
}
