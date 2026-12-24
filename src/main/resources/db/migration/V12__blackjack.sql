INSERT INTO CASINO_GAMES (
    KIND, NAME, SHORT_DESCRIPTION, DESCRIPTION, TYPE, RISK,
    MIN_PLAYERS, MAX_PLAYERS, MIN_ENTRY_CHIPS, MAX_ENTRY_CHIPS, FEATURED, HIDDEN, ADDED_AT
) VALUES (
    'blackjack',
    'Blackjack',
    'Acércate a 21 más que Neco-Arc, pero sin pasarte.',
    'Pide cartas para acercarte a 21 más que Neco-Arc. Si te pasas, pierdes. Con tus dos primeras cartas puedes doblar la apuesta, a cambio de recibir solo una carta más. Neco-Arc se planta con 17. Si ganas, recibes 2 veces tu apuesta, o 2,5 veces si tienes un blackjack: un as y una carta que vale 10. Si hay empate, la recuperas.',
    'chance', 'medium', 1, 1, 100, 50000, TRUE, FALSE, now()
);
