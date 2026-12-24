package com.necocasino.games;

/**
 * How long a race takes to show. The horses all go equally fast, steadily at first and then twice as fast every few
 * seconds, so that every race comes to an end. It never changes who wins. The game has the same sums (RacePace).
 */
record HorseRacePace(
    double speed,
    double hurryAfterSeconds,
    double doublingSeconds
) {

    double secondsAt(double distance) {
        double hurried = Math.max(distance - speed * hurryAfterSeconds, 0);
        double steady = distance - hurried;
        double reach = speed * doublingSeconds / Math.log(2);

        return steady / speed + doublingSeconds * Math.log1p(hurried / reach) / Math.log(2);
    }
}
