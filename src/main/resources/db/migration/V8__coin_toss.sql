INSERT INTO CASINO_GAMES (
    KIND, NAME, SHORT_DESCRIPTION, DESCRIPTION, TYPE, RISK,
    MIN_PLAYERS, MAX_PLAYERS, MIN_ENTRY_CHIPS, MAX_ENTRY_CHIPS, FEATURED, ADDED_AT
) VALUES (
    'coin_toss',
    'Cara o cruz',
    'Elige cara o cruz y dobla casi tu apuesta.',
    'Elige un lado, decide cuántas fichas apuestas y lanza la moneda. Si aciertas, recibes 1,95 veces tu apuesta; si fallas, la pierdes.',
    'chance', 'medium', 1, 1, 100, 50000, TRUE, now()
);
