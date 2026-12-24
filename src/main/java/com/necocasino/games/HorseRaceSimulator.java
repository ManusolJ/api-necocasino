package com.necocasino.games;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.random.RandomGenerator;

/**
 * Runs one race. The horses go straight ahead, all equally fast, and bounce off the walls and each other a little at
 * random, until one who can win touches the goal. If another gets there first, she stays there and nobody hits her. It goes from one bounce to the next instead of moving them bit by bit, so nobody
 * can go through a wall.
 *
 * Some starts are better than others, so which horse gets each one has to be drawn after the bets. The games repo has the
 * same rules to try its maps (RaceSimulator): change both together.
 */
class HorseRaceSimulator {

    /** How far from a clean bounce a horse can turn, in radians. */
    private static final double MAX_SWERVE = 0.25;
    /** How much of her speed takes her away from what she hit, at least: she never slides along it. */
    private static final double MIN_LEAVE = 0.15;
    /** A race this long means that the goal can't be reached. */
    private static final int MAX_BOUNCES = 20_000;

    private final RandomGenerator random;
    private final double horseRadius;
    private final Vector goal;
    private final double goalReach;
    private final List<Stretch> stretches = new ArrayList<>();
    private final List<Horse> horses = new ArrayList<>();

    private double distance = 0;

    HorseRaceSimulator(HorseRaceMap map, RandomGenerator random) {
        this.random = random;
        this.horseRadius = map.horseRadius();
        this.goal = new Vector(map.goal().x(), map.goal().y());
        this.goalReach = horseRadius + map.goal().radius();

        for (HorseRaceMap.Wall wall : map.walls()) {
            for (int i = 1; i < wall.points().size(); i++) {
                stretches.add(new Stretch(
                    Vector.of(wall.points().get(i - 1)),
                    Vector.of(wall.points().get(i)),
                    horseRadius + wall.thickness() / 2.0));
            }
        }

        for (HorseRaceMap.Point start : map.starts()) {
            double angle = random.nextDouble(-Math.PI, Math.PI);
            horses.add(new Horse(Vector.of(start), new Vector(Math.cos(angle), Math.sin(angle))));
        }
    }

    /** Runs a race that only the horses on some of the starts can win. */
    HorseRace run(IntPredicate canWin) {
        List<Horse> running = new ArrayList<>(horses);
        horses.forEach(this::turn);

        for (int bounce = 0; bounce < MAX_BOUNCES; bounce++) {
            Horse next = running.getFirst();
            Horse crashed = null;
            Horse other = null;

            for (Horse horse : running) {
                next = horse.hitsAt < next.hitsAt ? horse : next;
            }

            double step = next.hitsAt - distance;

            for (int i = 0; i < running.size(); i++) {
                for (int j = i + 1; j < running.size(); j++) {
                    double gap = gap(running.get(i), running.get(j));

                    if (gap < step) {
                        step = gap;
                        crashed = running.get(i);
                        other = running.get(j);
                    }
                }
            }

            if (Double.isInfinite(step)) {
                break;
            }

            distance += step;

            for (Horse horse : running) {
                horse.place = horse.place.plus(horse.direction.times(step));
            }

            if (crashed != null) {
                crash(crashed, other);
            } else if (next.hits == null) {
                if (canWin.test(horses.indexOf(next))) {
                    running.forEach(this::note);

                    return finish(next);
                }

                note(next);
                running.remove(next);
            } else {
                bounce(next, next.place.minus(next.hits.nearestTo(next.place)));
            }
        }

        throw new IllegalStateException("Nobody can reach the goal of this map");
    }

    private HorseRace finish(Horse winner) {
        return new HorseRace(
            horses.indexOf(winner),
            (int) Math.round(distance),
            horses.stream().map(horse -> List.copyOf(horse.path)).toList());
    }

    /** Whoever was going towards the other bounces off her. */
    private void crash(Horse horse, Horse other) {
        Vector away = horse.place.minus(other.place);
        boolean otherWasComing = other.direction.dot(away) > 0;

        if (horse.direction.dot(away) < 0) {
            bounce(horse, away);
        }

        if (otherWasComing) {
            bounce(other, away.times(-1));
        }
    }

    /** Turns a horse who hit something. The vector goes from it to her. */
    private void bounce(Horse horse, Vector away) {
        Vector normal = away.normalized();
        Vector direction = horse.direction
            .minus(normal.times(2 * horse.direction.dot(normal)))
            .rotated(random.nextDouble(-MAX_SWERVE, MAX_SWERVE));

        if (direction.dot(normal) < MIN_LEAVE) {
            Vector side = normal.perpendicular();
            double along = Math.copySign(Math.sqrt(1 - MIN_LEAVE * MIN_LEAVE), direction.dot(side));
            direction = normal.times(MIN_LEAVE).plus(side.times(along));
        }

        horse.direction = direction.normalized();
        turn(horse);
    }

    /** Writes down where she turns, and finds the first wall in her way, or the goal. */
    private void turn(Horse horse) {
        double nearest = wayToCircle(horse.place.minus(goal), horse.direction, goalReach);
        Stretch hits = null;

        for (Stretch stretch : stretches) {
            double way = stretch.wayFrom(horse.place, horse.direction);

            if (way < nearest) {
                nearest = way;
                hits = stretch;
            }
        }

        horse.hitsAt = distance + nearest;
        horse.hits = hits;
        note(horse);
    }

    private void note(Horse horse) {
        horse.path.add(new HorseRace.Turn(
            (int) Math.round(distance),
            (int) Math.round(horse.place.x()),
            (int) Math.round(horse.place.y())));
    }

    /** How far each of two horses can go before they touch: infinity if they won't. */
    private double gap(Horse horse, Horse other) {
        return wayToCircle(horse.place.minus(other.place), horse.direction.minus(other.direction), horseRadius * 2);
    }

    /** How far something goes until it touches a circle in the middle of everything: infinity if it won't. */
    private static double wayToCircle(Vector place, Vector velocity, double reach) {
        double approach = -place.dot(velocity);

        if (approach <= 0) {
            return Double.POSITIVE_INFINITY;
        }

        double outside = place.dot(place) - reach * reach;

        if (outside <= 0) {
            return 0;
        }

        double speed = velocity.dot(velocity);
        double root = approach * approach - speed * outside;

        return root < 0 ? Double.POSITIVE_INFINITY : (approach - Math.sqrt(root)) / speed;
    }

    private static class Horse {

        private final List<HorseRace.Turn> path = new ArrayList<>();

        private Vector place;
        private Vector direction;
        /** How far the race will have gone when she hits a wall or, if it is null, the goal. */
        private double hitsAt;
        private Stretch hits;

        private Horse(Vector place, Vector direction) {
            this.place = place;
            this.direction = direction;
        }
    }

    /** A straight part of a wall, and how near its middle line the middle of a horse can get. */
    private record Stretch(
        Vector from,
        Vector to,
        double reach
    ) {

        private double wayFrom(Vector place, Vector direction) {
            double way = Math.min(
                wayToCircle(place.minus(from), direction, reach),
                wayToCircle(place.minus(to), direction, reach));

            Vector along = to.minus(from).normalized();
            Vector side = along.perpendicular();
            Vector normal = side.dot(place.minus(from)) < 0 ? side.times(-1) : side;
            double approach = -direction.dot(normal);

            if (approach <= 0) {
                return way;
            }

            double toSide = Math.max((normal.dot(place.minus(from)) - reach) / approach, 0);
            double landing = along.dot(place.plus(direction.times(toSide)).minus(from));

            return landing >= 0 && landing <= to.minus(from).length() ? Math.min(way, toSide) : way;
        }

        private Vector nearestTo(Vector place) {
            Vector whole = to.minus(from);
            double part = place.minus(from).dot(whole) / whole.dot(whole);

            return from.plus(whole.times(Math.clamp(part, 0.0, 1.0)));
        }
    }

    private record Vector(
        double x,
        double y
    ) {

        private static Vector of(HorseRaceMap.Point point) {
            return new Vector(point.x(), point.y());
        }

        private Vector plus(Vector other) {
            return new Vector(x + other.x, y + other.y);
        }

        private Vector minus(Vector other) {
            return new Vector(x - other.x, y - other.y);
        }

        private Vector times(double factor) {
            return new Vector(x * factor, y * factor);
        }

        private double dot(Vector other) {
            return x * other.x + y * other.y;
        }

        private double length() {
            return Math.sqrt(dot(this));
        }

        private Vector normalized() {
            return times(1 / length());
        }

        private Vector perpendicular() {
            return new Vector(-y, x);
        }

        private Vector rotated(double angle) {
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);

            return new Vector(x * cos - y * sin, x * sin + y * cos);
        }
    }
}
