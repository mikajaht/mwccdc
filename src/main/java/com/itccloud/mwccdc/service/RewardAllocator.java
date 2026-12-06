package com.itccloud.mwccdc.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class RewardAllocator {
    private RewardAllocator() {
    }

    public record Candidate(long preferenceId, String occupation,
            LocalDateTime reservationTime) {
    }

    public static List<Candidate> select(List<Candidate> candidates, int capacity,
            String stand, Random random) {
        if (capacity < 0) {
            throw new IllegalArgumentException("Seat capacity cannot be negative.");
        }
        List<Candidate> remaining = new ArrayList<>(candidates);
        int count = Math.min(capacity, remaining.size());

        switch (stand) {
            case "EAST", "WEST":
                remaining.sort(Comparator.comparing(Candidate::reservationTime)
                        .thenComparingLong(Candidate::preferenceId));
                return new ArrayList<>(remaining.subList(0, count));
            case "SOUTH":
                Collections.shuffle(remaining, random);
                return new ArrayList<>(remaining.subList(0, count));
            case "NORTH":
                List<Candidate> winners = new ArrayList<>();
                while (winners.size() < count) {
                    double totalWeight = 0;
                    for (Candidate candidate : remaining) {
                        totalWeight += weight(candidate);
                    }
                    double draw = random.nextDouble() * totalWeight;
                    double cumulativeWeight = 0;
                    int selected = remaining.size() - 1;
                    for (int i = 0; i < remaining.size(); i++) {
                        cumulativeWeight += weight(remaining.get(i));
                        if (draw < cumulativeWeight) {
                            selected = i;
                            break;
                        }
                    }
                    winners.add(remaining.remove(selected));
                }
                return winners;
            default:
                throw new IllegalArgumentException("Unknown stand: " + stand);
        }
    }

    private static double weight(Candidate candidate) {
        return "MLT".equals(candidate.occupation()) ? 0.8 : 0.2;
    }
}
