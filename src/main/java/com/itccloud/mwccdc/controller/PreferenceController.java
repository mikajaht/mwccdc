package com.itccloud.mwccdc.controller;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@PropertySource("classpath:stadium.properties")
public class PreferenceController {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS")
                    .withResolverStyle(ResolverStyle.STRICT);

    private final Environment environment;
    private final JdbcTemplate jdbc;

    public PreferenceController(Environment environment, JdbcTemplate jdbc) {
        this.environment = environment;
        this.jdbc = jdbc;
    }

    @GetMapping("/preferences")
    public String preferences(Model model) {
        List<StandSummary> summaries = new ArrayList<>();

        String[] stands = environment
                .getRequiredProperty("stadium.stands")
                .split(",");

        for (String stand : stands) {
            String position = stand.trim();
            String prefix = "stadium." + position + ".";

            int availableSeats = Integer.parseInt(
                    environment.getRequiredProperty(prefix + "availableSeats"));

            Long preferredCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM fan_preference WHERE preferred_stand = ?",
                    Long.class, position.toUpperCase(Locale.ROOT));
            int preferredSeats = Math.toIntExact(preferredCount == null ? 0L : preferredCount);

            BigDecimal discountPrice = new BigDecimal(
                    environment.getRequiredProperty(prefix + "discountPrice"));

            summaries.add(new StandSummary(
                    position, availableSeats, preferredSeats, discountPrice));
        }

        model.addAttribute("summaries", summaries);
        return "preferences";
    }

    @PostMapping("/preferences/add")
    @Transactional
    public String add(@ModelAttribute PreferenceInput input,
            RedirectAttributes redirect) {
        jdbc.execute("LOCK TABLE fan_preference IN SHARE ROW EXCLUSIVE MODE");
        List<String> errors = validate(List.of(input), true);

        if (!errors.isEmpty()) {
            redirect.addFlashAttribute("error", String.join(" ", errors));
            return "redirect:/preferences";
        }

        jdbc.update("DELETE FROM reward_result");
        insertPreference(input);

        redirect.addFlashAttribute("message", "Preference added.");
        return "redirect:/preferences";
    }

    @PostMapping("/preferences/import/preview")
    @ResponseBody
    public ResponseEntity<?> previewImport(@RequestBody List<PreferenceInput> inputs) {
        return preview(inputs, false);
    }

    @PostMapping("/preferences/append/preview")
    @ResponseBody
    public ResponseEntity<?> previewAppend(@RequestBody List<PreferenceInput> inputs) {
        return preview(inputs, true);
    }

    private ResponseEntity<?> preview(List<PreferenceInput> inputs, boolean append) {
        List<String> errors = validate(inputs, append);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errors", errors));
        }
        return ResponseEntity.ok(Map.of("count", inputs.size(), "preferences", inputs));
    }

    @PostMapping("/preferences/import/submit")
    @ResponseBody
    @Transactional
    public ResponseEntity<?> submitImport(@RequestBody List<PreferenceInput> inputs) {
        return saveImport(inputs, false);
    }

    @PostMapping("/preferences/append/submit")
    @ResponseBody
    @Transactional
    public ResponseEntity<?> submitAppend(@RequestBody List<PreferenceInput> inputs) {
        return saveImport(inputs, true);
    }

    private ResponseEntity<?> saveImport(List<PreferenceInput> inputs, boolean append) {
        jdbc.execute("LOCK TABLE fan_preference IN SHARE ROW EXCLUSIVE MODE");
        List<String> errors = validate(inputs, append);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("errors", errors));
        }

        jdbc.update("DELETE FROM reward_result");
        if (!append) {
            jdbc.update("DELETE FROM fan_preference");
        }
        for (PreferenceInput input : inputs) {
            insertPreference(input);
        }
        return ResponseEntity.ok(Map.of(
                "message", append ? "Preferences appended." : "Preferences imported.",
                "count", inputs.size()));
    }

    private List<String> validate(List<PreferenceInput> inputs,
            boolean checkDatabase) {
        List<String> errors = new ArrayList<>();

        if (inputs == null || inputs.isEmpty()) {
            errors.add("Provide at least one preference.");
            return errors;
        }

        Set<List<String>> names = new HashSet<>();

        for (int i = 0; i < inputs.size(); i++) {
            PreferenceInput input = inputs.get(i);
            String row = "Entry " + (i + 1) + ": ";

            if (input == null) {
                errors.add(row + "is empty.");
                continue;
            }

            String first = clean(input.getFirstName());
            String last = clean(input.getLastName());
            String email = clean(input.getEmail());
            String phone = clean(input.getPhone());
            String occupation = clean(input.getFirstOccupation())
                    .toUpperCase(Locale.ROOT);
            String stand = clean(input.getPreferredStand())
                    .toUpperCase(Locale.ROOT);
            String time = clean(input.getReservationTime());

            if (first.isEmpty() || last.isEmpty() || email.isEmpty()
                    || phone.isEmpty() || occupation.isEmpty()
                    || stand.isEmpty() || time.isEmpty()) {
                errors.add(row + "all fields are required.");
                continue;
            }

            if (first.length() > 100 || last.length() > 100
                    || email.length() > 254 || phone.length() > 30) {
                errors.add(row + "a name, email, or phone exceeds its allowed length.");
            }

            if (!Set.of("STU", "EDU", "MLT", "OTH").contains(occupation)) {
                errors.add(row + "occupation must be STU, EDU, MLT, or OTH.");
            }

            if (!Set.of("EAST", "WEST", "SOUTH", "NORTH").contains(stand)) {
                errors.add(row + "stand must be EAST, WEST, SOUTH, or NORTH.");
            }

            try {
                LocalDateTime.parse(time, TIMESTAMP_FORMAT);
            } catch (Exception e) {
                errors.add(row
                        + "reservation time must use yyyy-MM-dd HH:mm:ss.SSS.");
            }

            List<String> nameKey = List.of(
                    first.toLowerCase(Locale.ROOT), last.toLowerCase(Locale.ROOT));
            if (!names.add(nameKey)) {
                errors.add(row + "duplicate name in this submission: " + first + " " + last + ".");
            }

            if (checkDatabase) {
                Integer count = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM fan_preference "
                                + "WHERE LOWER(BTRIM(first_name)) = ? "
                                + "AND LOWER(BTRIM(last_name)) = ?",
                        Integer.class,
                        first.toLowerCase(Locale.ROOT),
                        last.toLowerCase(Locale.ROOT));

                if (count != null && count > 0) {
                    errors.add(row + "name already in the database: " + first + " " + last + ".");
                }
            }
        }

        return errors;
    }

    private void insertPreference(PreferenceInput input) {
        LocalDateTime reservationTime = LocalDateTime.parse(
                clean(input.getReservationTime()), TIMESTAMP_FORMAT);

        jdbc.update("""
                INSERT INTO fan_preference
                    (first_name, last_name, email, phone, occupation_code,
                     preferred_stand, reservation_time)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                clean(input.getFirstName()),
                clean(input.getLastName()),
                clean(input.getEmail()),
                clean(input.getPhone()),
                clean(input.getFirstOccupation()).toUpperCase(Locale.ROOT),
                clean(input.getPreferredStand()).toUpperCase(Locale.ROOT),
                Timestamp.valueOf(reservationTime));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public static class PreferenceInput {
        private String firstName;
        private String lastName;
        private String email;
        private String phone;
        private String firstOccupation;
        private String preferredStand;
        private String reservationTime;

        public String getFirstName() {
            return firstName;
        }

        public void setFirstName(String firstName) {
            this.firstName = firstName;
        }

        public String getLastName() {
            return lastName;
        }

        public void setLastName(String lastName) {
            this.lastName = lastName;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getPhone() {
            return phone;
        }

        public void setPhone(String phone) {
            this.phone = phone;
        }

        public String getFirstOccupation() {
            return firstOccupation;
        }

        public void setFirstOccupation(String firstOccupation) {
            this.firstOccupation = firstOccupation;
        }

        public String getPreferredStand() {
            return preferredStand;
        }

        public void setPreferredStand(String preferredStand) {
            this.preferredStand = preferredStand;
        }

        public String getReservationTime() {
            return reservationTime;
        }

        public void setReservationTime(String reservationTime) {
            this.reservationTime = reservationTime;
        }
    }

    public static class StandSummary {
        private final String position;
        private final int availableSeats;
        private final int preferredSeats;
        private final BigDecimal discountPrice;

        public StandSummary(String position, int availableSeats,
                int preferredSeats, BigDecimal discountPrice) {
            this.position = position;
            this.availableSeats = availableSeats;
            this.preferredSeats = preferredSeats;
            this.discountPrice = discountPrice;
        }

        public String getPosition() {
            return position;
        }

        public int getAvailableSeats() {
            return availableSeats;
        }

        public int getPreferredSeats() {
            return preferredSeats;
        }

        public BigDecimal getDiscountPrice() {
            return discountPrice;
        }

        public BigDecimal getEstimatedEarnings() {
            int seats = Math.min(preferredSeats, availableSeats);
            return discountPrice.multiply(BigDecimal.valueOf(seats));
        }
    }
}