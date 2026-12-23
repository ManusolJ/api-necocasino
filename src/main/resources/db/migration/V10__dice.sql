INSERT INTO CASINO_GAMES (
    KIND, NAME, SHORT_DESCRIPTION, DESCRIPTION, TYPE, RISK,
    MIN_PLAYERS, MAX_PLAYERS, MIN_ENTRY_CHIPS, MAX_ENTRY_CHIPS, FEATURED, ADDED_AT
) VALUES (
    'dice',
    'Dados',
    'Apuesta a que sale alto o bajo. Tú decides el riesgo.',
    'Elige un número del 5 al 95 y tira del 1 al 100. Puedes apostar a que sale más alto que tu número o a que no lo supera. Cuanto más difícil sea acertar, mayor es el premio, de 1,02 a 19,5 veces tu apuesta.',
    'chance', 'variable', 1, 1, 100, 50000, TRUE, now()
);
