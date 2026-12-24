package com.necocasino.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import tools.jackson.databind.json.JsonMapper;

import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** What has to be true of every race, on the maps the API has. The same seed always runs the same race. */
class HorseRaceSimulatorTest {

    private static final int RACES = 200;
    /** Places and distances are rounded to whole units: this is the most that two of each can add up to. */
    private static final double ROUNDING = 2.5;

    @Test
    void goesStraightFromTurnToTurnAndNeverIntoAWall() throws IOException {
        for (HorseRaceMap map : maps()) {
            for (HorseRace race : races(map)) {
                for (List<HorseRace.Turn> path : race.paths()) {
                    for (int i = 1; i < path.size(); i++) {
                        HorseRace.Turn from = path.get(i - 1);
                        HorseRace.Turn to = path.get(i);

                        assertThat(Point2D.distance(from.x(), from.y(), to.x(), to.y()))
                            .isCloseTo(to.distance() - from.distance(), within(ROUNDING));
                        assertThat(roomToWalls(map, from, to)).isGreaterThan(map.horseRadius() - ROUNDING);
                    }
                }
            }
        }
    }

    @Test
    void endsWhenTheWinnerAndNobodyElseTouchesTheGoal() throws IOException {
        for (HorseRaceMap map : maps()) {
            for (HorseRace race : races(map)) {
                assertThat(race.paths()).hasSameSizeAs(map.starts());

                for (int horse = 0; horse < race.paths().size(); horse++) {
                    HorseRace.Turn last = race.paths().get(horse).getLast();
                    double toGoal = Point2D.distance(last.x(), last.y(), map.goal().x(), map.goal().y());

                    assertThat(last.distance()).isEqualTo(race.distance());
                    assertAtGoal(map, toGoal, horse == race.winner());
                }
            }
        }
    }

    @Test
    void keepsTheHorsesApart() throws IOException {
        for (HorseRaceMap map : maps()) {
            for (HorseRace race : races(map).subList(0, 20)) {
                for (int distance = 0; distance < race.distance(); distance += 10) {
                    List<Point2D> places = placesAt(race, distance);

                    for (int i = 0; i < places.size(); i++) {
                        for (int j = i + 1; j < places.size(); j++) {
                            assertThat(places.get(i).distance(places.get(j)))
                                .isGreaterThan(map.horseRadius() * 2 - ROUNDING);
                        }
                    }
                }
            }
        }
    }

    @Test
    void endsEveryRaceInAReasonableTime() throws IOException {
        for (HorseRaceMap map : maps()) {
            assertThat(races(map)).allSatisfy(
                race -> assertThat(map.pace().secondsAt(race.distance())).isBetween(2.0, 90.0));
        }
    }

    /** Whoever can't win waits at the goal, out of the way: the others can go through her. */
    @Test
    void goesOnUntilSomeoneWhoCanWinArrives() throws IOException {
        for (HorseRaceMap map : maps()) {
            int arrivedBefore = 0;

            for (int seed = 0; seed < RACES; seed++) {
                HorseRace race = new HorseRaceSimulator(map, new Random(seed)).run(start -> start < 2);
                assertThat(race.winner()).isLessThan(2);
                assertThat(map.pace().secondsAt(race.distance())).isLessThan(90.0);

                for (int horse = 0; horse < race.paths().size(); horse++) {
                    HorseRace.Turn last = race.paths().get(horse).getLast();
                    double toGoal = Point2D.distance(last.x(), last.y(), map.goal().x(), map.goal().y());
                    boolean arrived = last.distance() < race.distance();
                    arrivedBefore += arrived ? 1 : 0;

                    assertAtGoal(map, toGoal, arrived || horse == race.winner());
                    assertThat(arrived && horse < 2).isFalse();
                }
            }

            assertThat(arrivedBefore).isPositive();
        }
    }

    @Test
    void refusesAMapWithoutAWayToTheGoal() throws IOException {
        HorseRaceMap map = maps().getFirst();
        List<HorseRaceMap.Wall> walls = new ArrayList<>(map.walls());
        walls
            .add(new HorseRaceMap.Wall(20, List.of(new HorseRaceMap.Point(0, 500), new HorseRaceMap.Point(1000, 500))));
        HorseRaceMap closed = new HorseRaceMap(map.horseRadius(), map.goal(), map.starts(), walls, map.pace());

        assertThatThrownBy(() -> new HorseRaceSimulator(closed, new Random(1)).run(start -> true))
            .isInstanceOf(IllegalStateException.class);
    }

    /** The game works out the same, in test_race_simulator.gd. */
    @ParameterizedTest
    @CsvSource({"0, 0", "1250, 12.5", "2000, 20", "3154.15, 28", "5462.46, 36"})
    void goesTwiceAsFastEveryEightSecondsAfterTheFirstTwenty(double distance, double seconds) {
        assertThat(new HorseRacePace(100, 20, 8).secondsAt(distance)).isCloseTo(seconds, within(0.001));
    }

    /** Someone can be just about to touch it when another does. */
    private void assertAtGoal(HorseRaceMap map, double toGoal, boolean arrived) {
        double touching = map.horseRadius() + map.goal().radius();

        if (arrived) {
            assertThat(toGoal).isCloseTo(touching, within(ROUNDING));
        } else {
            assertThat(toGoal).isGreaterThan(touching - ROUNDING);
        }
    }

    private List<HorseRaceMap> maps() throws IOException {
        List<HorseRaceMap> maps = new ArrayList<>();

        for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:horse-race/*.json")) {
            try (InputStream json = file.getInputStream()) {
                maps.add(JsonMapper.shared().readValue(json, HorseRaceMap.class));
            }
        }

        assertThat(maps).isNotEmpty();

        return maps;
    }

    private List<HorseRace> races(HorseRaceMap map) {
        return IntStream.range(0, RACES)
            .mapToObj(seed -> new HorseRaceSimulator(map, new Random(seed)).run(start -> true)).toList();
    }

    /** How near the middle of a horse gets to the edge of a wall. */
    private double roomToWalls(HorseRaceMap map, HorseRace.Turn from, HorseRace.Turn to) {
        Line2D way = new Line2D.Double(from.x(), from.y(), to.x(), to.y());
        double room = Double.POSITIVE_INFINITY;

        for (HorseRaceMap.Wall wall : map.walls()) {
            for (int i = 1; i < wall.points().size(); i++) {
                HorseRaceMap.Point start = wall.points().get(i - 1);
                HorseRaceMap.Point end = wall.points().get(i);
                Line2D line = new Line2D.Double(start.x(), start.y(), end.x(), end.y());
                double nearest = way.intersectsLine(line)
                    ? 0
                    : Math.min(
                        Math.min(way.ptSegDist(line.getP1()), way.ptSegDist(line.getP2())),
                        Math.min(line.ptSegDist(way.getP1()), line.ptSegDist(way.getP2())));

                room = Math.min(room, nearest - wall.thickness() / 2.0);
            }
        }

        return room;
    }

    private List<Point2D> placesAt(HorseRace race, int distance) {
        return race.paths().stream().map(path -> placeAt(path, distance)).toList();
    }

    private Point2D placeAt(List<HorseRace.Turn> path, int distance) {
        int next = 1;

        while (path.get(next).distance() < distance) {
            next++;
        }

        HorseRace.Turn from = path.get(next - 1);
        HorseRace.Turn to = path.get(next);
        double part = to.distance() == from.distance()
            ? 1
            : (double) (distance - from.distance()) / (to.distance() - from.distance());

        return new Point2D.Double(from.x() + part * (to.x() - from.x()), from.y() + part * (to.y() - from.y()));
    }
}
