package com.itccloud.mwccdc.controller;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PersonsController {

    @GetMapping("/persons")
    public String showPersons(Model model) throws IOException {
        List<String[]> persons = new ArrayList<>();
        ClassPathResource file = new ClassPathResource("persons.csv");

        try (Reader reader = new InputStreamReader(
                    file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser csv = CSVFormat.DEFAULT.builder()
                    .setTrim(true)
                    .setIgnoreSurroundingSpaces(true)
                    .get()
                    .parse(reader)) {

            for (CSVRecord row : csv) {
                persons.add(new String[] {
                    row.get(0),
                    row.get(1),
                    row.get(2),
                    row.get(3)
                });
            }
        }

        model.addAttribute("persons", persons);
        return "persons";
    }
}