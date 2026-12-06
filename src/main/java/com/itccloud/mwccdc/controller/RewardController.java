package com.itccloud.mwccdc.controller;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

import com.itccloud.mwccdc.service.RewardAllocator;
import com.itccloud.mwccdc.service.RewardAllocator.Candidate;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@PropertySource("classpath:stadium.properties")
public class RewardController {
    private final Environment environment;
    private final JdbcTemplate jdbc;
    private final Random random = new Random();

    public RewardController(Environment environment, JdbcTemplate jdbc) {
        this.environment = environment;
        this.jdbc = jdbc;
    }

    @PostMapping("/preferences/reward")
    @Transactional
    public String reward(RedirectAttributes redirect) {
        jdbc.execute("LOCK TABLE fan_preference IN SHARE ROW EXCLUSIVE MODE");
        jdbc.execute("LOCK TABLE reward_result IN SHARE ROW EXCLUSIVE MODE");

        List<Allocation> allocations = new ArrayList<>();
        Set<String> allSeats = new HashSet<>();
        for (String position : List.of("East", "West", "South", "North")) {
            String prefix = "stadium." + position + ".";
            int capacity = Integer.parseInt(
                    environment.getRequiredProperty(prefix + "availableSeats"));
            List<String> seats = List.of(environment.getRequiredProperty(
                    prefix + "reservedSeats").split(","))
                    .stream().map(String::trim).toList();
            if (capacity < 0 || seats.size() != capacity) {
                throw new IllegalStateException("Check seat configuration for " + position);
            }
            for (String seat : seats) {
                if (seat.isEmpty() || seat.length() > 4 || !allSeats.add(seat)) {
                    throw new IllegalStateException("Invalid or duplicate configured seat: " + seat);
                }
            }
            String stand = position.toUpperCase(Locale.ROOT);
            List<Candidate> candidates = jdbc.query("""
                    SELECT preference_id, occupation_code, reservation_time
                    FROM fan_preference WHERE preferred_stand = ?
                    ORDER BY reservation_time, preference_id
                    """, (rs, rowNum) -> new Candidate(rs.getLong("preference_id"),
                            rs.getString("occupation_code"),
                            rs.getTimestamp("reservation_time").toLocalDateTime()), stand);
            List<Candidate> winners = RewardAllocator.select(candidates, capacity, stand, random);
            for (int i = 0; i < winners.size(); i++) {
                allocations.add(new Allocation(winners.get(i).preferenceId(), seats.get(i)));
            }
        }

        jdbc.update("DELETE FROM reward_result");
        for (Allocation allocation : allocations) {
            jdbc.update("INSERT INTO reward_result (preference_id, seat_number) VALUES (?, ?)",
                    allocation.preferenceId(), allocation.seatNumber());
        }
        redirect.addFlashAttribute("message", allocations.size() + " seat(s) awarded.");
        return "redirect:/rewards";
    }

    @GetMapping("/rewards")
    public String rewards(Model model) {
        model.addAttribute("rewards", jdbc.query("""
                SELECT p.first_name, p.last_name, p.email, p.phone,
                       p.preferred_stand, r.seat_number
                FROM reward_result r
                JOIN fan_preference p ON p.preference_id = r.preference_id
                ORDER BY p.preferred_stand, r.seat_number
                """, (rs, rowNum) -> new RewardResult(
                        rs.getString("first_name"), rs.getString("last_name"),
                        rs.getString("email"), rs.getString("phone"),
                        rs.getString("preferred_stand"), rs.getString("seat_number"))));
        return "rewards";
    }

    private record Allocation(long preferenceId, String seatNumber) {
    }

    public static class RewardResult {
        private final String firstName;
        private final String lastName;
        private final String email;
        private final String phone;
        private final String preferredStand;
        private final String seatNumber;

        public RewardResult(String firstName, String lastName, String email,
                String phone, String preferredStand, String seatNumber) {
            this.firstName = firstName;
            this.lastName = lastName;
            this.email = email;
            this.phone = phone;
            this.preferredStand = preferredStand;
            this.seatNumber = seatNumber;
        }

        public String getFirstName() { return firstName; }
        public String getLastName() { return lastName; }
        public String getEmail() { return email; }
        public String getPhone() { return phone; }
        public String getPreferredStand() { return preferredStand; }
        public String getSeatNumber() { return seatNumber; }
    }
}
