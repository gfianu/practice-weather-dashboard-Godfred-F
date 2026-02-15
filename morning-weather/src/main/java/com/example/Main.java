package com.example;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;

public class Main {

    // OpenWeatherMap "Current Weather Data" endpoint
    // Docs: https://openweathermap.org/current  (uses /data/2.5/weather) :contentReference[oaicite:4]{index=4}
    private static final String BASE_URL = "https://api.openweathermap.org/data/2.5/weather";

    private static final HttpClient http = HttpClient.newHttpClient();
    private static final ObjectMapper mapper = new ObjectMapper();

    public static void main(String[] args) {
        String apiKey = System.getenv("OPENWEATHER_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.out.println("ERROR: Missing OPENWEATHER_API_KEY environment variable.");
            System.out.println("Set it and re-run. (OpenWeather API keys are required.)");
            return;
        }

        // 2–3 cities (you can change these)
        Map<Integer, String> cities = new LinkedHashMap<>();
        cities.put(1, "Bethlehem,US");
        cities.put(2, "Philadelphia,US");
        cities.put(3, "New York,US");

        try (Scanner scanner = new Scanner(System.in)) {
            while (true) {
                printHeader();
                printMenu(cities);

                String choice = scanner.nextLine().trim();
                if (choice.equalsIgnoreCase("q")) {
                    System.out.println("Goodbye.");
                    return;
                }

                if (choice.equals("4")) {
                    System.out.print("Enter a city (example: London,UK or Austin,US): ");
                    String customCity = scanner.nextLine().trim();
                    if (customCity.isBlank()) continue;
                    showWeatherDashboard(customCity, apiKey);
                    pause(scanner);
                    continue;
                }

                int option;
                try {
                    option = Integer.parseInt(choice);
                } catch (NumberFormatException e) {
                    System.out.println("Invalid choice. Try again.");
                    pause(scanner);
                    continue;
                }

                String city = cities.get(option);
                if (city == null) {
                    System.out.println("Invalid choice. Try again.");
                    pause(scanner);
                    continue;
                }

                showWeatherDashboard(city, apiKey);
                pause(scanner);
            }
        }
    }

    private static void printHeader() {
        String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEE, MMM d yyyy  h:mm a"));
        System.out.println("======================================");
        System.out.println("  Morning Weather Dashboard  |  " + now);
        System.out.println("======================================");
    }

    private static void printMenu(Map<Integer, String> cities) {
        System.out.println("Choose a city:");
        for (Map.Entry<Integer, String> entry : cities.entrySet()) {
            System.out.printf("  %d) %s%n", entry.getKey(), entry.getValue());
        }
        System.out.println("  4) Enter a custom city");
        System.out.println("  q) Quit");
        System.out.print("> ");
    }

    private static void pause(Scanner scanner) {
        System.out.println();
        System.out.print("Press Enter to continue...");
        scanner.nextLine();
        System.out.println();
    }

    private static void showWeatherDashboard(String city, String apiKey) {
        try {
            WeatherData data = fetchCurrentWeather(city, apiKey);
            System.out.println();
            System.out.println("-------- Current Conditions --------");
            System.out.println("City:        " + data.cityName);
            System.out.printf ("Temp:        %.1f °F%n", data.tempF);
            System.out.println("Description: " + titleCase(data.description));
            System.out.println("Humidity:    " + data.humidity + "%");
            System.out.println("-----------------------------------");
        } catch (WeatherException e) {
            System.out.println();
            System.out.println("Could not fetch weather: " + e.getMessage());
            System.out.println("Tip: if you just created your API key, it may take a bit to activate.");
        }
    }

    private static WeatherData fetchCurrentWeather(String city, String apiKey) throws WeatherException {
        // units=imperial gives Fahrenheit; use metric for Celsius.
        String encodedCity = URLEncoder.encode(city, StandardCharsets.UTF_8);
        String url = BASE_URL + "?q=" + encodedCity + "&appid=" + apiKey + "&units=imperial";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            throw new WeatherException("Network error: " + e.getMessage());
        }

        int status = response.statusCode();
        String body = response.body();

        // Common cases: 401 (bad key), 404 (city not found)
        if (status == 401) {
            throw new WeatherException("Unauthorized (401). Check OPENWEATHER_API_KEY.");
        }
        if (status == 404) {
            throw new WeatherException("City not found (404). Try 'City,CountryCode' (e.g., London,UK).");
        }
        if (status < 200 || status >= 300) {
            throw new WeatherException("API error (" + status + "): " + safeSnippet(body));
        }

        try {
            JsonNode root = mapper.readTree(body);

            String cityName = root.path("name").asText(city);
            double temp = root.path("main").path("temp").asDouble(Double.NaN);
            int humidity = root.path("main").path("humidity").asInt(-1);
            String description = root.path("weather").isArray() && root.path("weather").size() > 0
                    ? root.path("weather").get(0).path("description").asText("N/A")
                    : "N/A";

            if (Double.isNaN(temp) || humidity < 0) {
                throw new WeatherException("Unexpected API response format.");
            }

            return new WeatherData(cityName, temp, humidity, description);
        } catch (IOException e) {
            throw new WeatherException("Failed to parse JSON: " + e.getMessage());
        }
    }

    private static String safeSnippet(String s) {
        if (s == null) return "";
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() <= 140 ? s : s.substring(0, 140) + "...";
    }

    private static String titleCase(String s) {
        if (s == null || s.isBlank()) return s;
        String[] parts = s.toLowerCase().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (!p.isEmpty()) sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            if (i < parts.length - 1) sb.append(" ");
        }
        return sb.toString();
    }

    private static class WeatherData {
        final String cityName;
        final double tempF;
        final int humidity;
        final String description;

        WeatherData(String cityName, double tempF, int humidity, String description) {
            this.cityName = cityName;
            this.tempF = tempF;
            this.humidity = humidity;
            this.description = description;
        }
    }

    private static class WeatherException extends Exception {
        WeatherException(String message) {
            super(message);
        }
    }
}
