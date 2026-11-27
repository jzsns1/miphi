import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Duration;
import java.util.Locale;

public class WeatherApp {
    private static final URI FORECAST_URL = URI.create("https://api.weather.yandex.ru/v2/forecast");

    public static void main(String[] args) {
        try {
            if (args.length != 0 && args.length != 3) {
                throw new IllegalArgumentException("Укажите три аргумента: широту, долготу и число суток.");
            }
            double latitude = args.length == 0 ? 55.75 : Double.parseDouble(args[0]);
            double longitude = args.length == 0 ? 37.62 : Double.parseDouble(args[1]);
            int limit = args.length == 0 ? 3 : Integer.parseInt(args[2]);
            if (!Double.isFinite(latitude) || Math.abs(latitude) > 90
                    || !Double.isFinite(longitude) || Math.abs(longitude) > 180 || limit < 1) {
                throw new IllegalArgumentException("Широта должна быть от −90 до 90, долгота от −180 до 180, число суток больше нуля.");
            }

            String key = System.getenv("YANDEX_WEATHER_KEY");
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("Задайте ключ API в переменной окружения YANDEX_WEATHER_KEY.");
            }

            HttpResponse<String> response = fetchWeather(FORECAST_URL, latitude, longitude, limit, key.trim());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                System.out.println(response.body());
                String message = "Яндекс Погода вернула HTTP " + status + ".";
                if (status == 401 || status == 403) {
                    message += " Проверьте ключ и доступ тарифа к REST v2.";
                }
                throw new IOException(message);
            }
            printWeather(response.body(), limit, System.out);
        } catch (NumberFormatException e) {
            System.err.println("Укажите координаты числами через точку и целое число суток.");
            System.exit(1);
        } catch (IllegalArgumentException | IOException | JsonParseException e) {
            System.err.println("Ошибка: " + e.getMessage());
            System.exit(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Запрос прерван.");
            System.exit(1);
        }
    }

    static HttpResponse<String> fetchWeather(URI endpoint, double latitude, double longitude, int limit, String key)
            throws IOException, InterruptedException {
        URI url = URI.create(endpoint + "?lat=" + latitude + "&lon=" + longitude + "&limit=" + limit);
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(20))
                .header("X-Yandex-Weather-Key", key)
                .GET()
                .build();
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    static void printWeather(String json, int limit, PrintStream out) {
        out.println(json);

        JsonElement weather = JsonParser.parseString(json);
        if (!weather.isJsonObject()) {
            throw new IllegalArgumentException("Ответ API должен быть объектом JSON.");
        }

        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU"));
        format.setMaximumFractionDigits(2);
        JsonElement current = field(field(weather, "fact"), "temp");
        if (isNumber(current)) {
            out.printf("Текущая температура: %s °C%n", format.format(current.getAsBigDecimal()));
        } else {
            out.println("Текущая температура: нет значения fact.temp.");
        }

        JsonElement forecast = field(weather, "forecasts");
        JsonArray days = forecast != null && forecast.isJsonArray() ? forecast.getAsJsonArray() : new JsonArray();
        double sum = 0;
        int count = 0;
        for (int i = 0; i < Math.min(limit, days.size()); i++) {
            JsonElement day = field(field(days.get(i), "parts"), "day");
            JsonElement average = field(day, "temp_avg");
            if (isNumber(average)) {
                sum += average.getAsDouble();
                count++;
            }
        }
        if (count == 0) {
            out.println("Средняя дневная температура: нет дневных прогнозов с temp_avg.");
        } else {
            out.printf("Средняя дневная температура по прогнозу (%d из %d): %s °C%n",
                    count, limit, format.format(sum / count));
        }
    }

    private static JsonElement field(JsonElement object, String name) {
        return object != null && object.isJsonObject() ? object.getAsJsonObject().get(name) : null;
    }

    private static boolean isNumber(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }
}
