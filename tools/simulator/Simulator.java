import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Pretends to be many phones around Nairobi so the map can be demoed with one real phone.
 *
 * <p>Runs straight from source with no build step (Java 21+):
 *
 * <pre>
 *   java tools/simulator/Simulator.java demo
 *   java tools/simulator/Simulator.java join kzf0tv 3
 *   java tools/simulator/Simulator.java restore kzf0tv
 *   java tools/simulator/Simulator.java random
 * </pre>
 *
 * Set GRIDPULSE_URL to point at a deployed server (default http://localhost:8080).
 */
public class Simulator {

    record Area(String name, double lat, double lon) {
    }

    static final List<Area> AREAS = List.of(
            new Area("Westlands", -1.2676, 36.8108),
            new Area("Kilimani", -1.2898, 36.7836),
            new Area("Lavington", -1.2773, 36.7686),
            new Area("Parklands", -1.2615, 36.8236),
            new Area("Eastleigh", -1.2747, 36.8502),
            new Area("South B", -1.3105, 36.8379),
            new Area("Kibera", -1.3133, 36.7876),
            new Area("Lang'ata", -1.3398, 36.7643),
            new Area("Embakasi", -1.3223, 36.8988),
            new Area("Kasarani", -1.2210, 36.8975),
            new Area("Ruaka", -1.2050, 36.7820),
            new Area("Donholm", -1.2966, 36.8888));

    static final int PHONES_PER_AREA = 6;
    static final String BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz";

    static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    static final String server = System.getenv().getOrDefault("GRIDPULSE_URL", "http://localhost:8080");
    static final Random random = new Random();

    public static void main(String[] args) throws Exception {
        String command = args.length == 0 ? "help" : args[0];
        switch (command) {
            case "demo" -> demo();
            case "random" -> randomOutages();
            case "heartbeats" -> heartbeatAll();
            case "join" -> join(requireArg(args, 1, "cell"), args.length > 2 ? Integer.parseInt(args[2]) : 3);
            case "restore" -> restore(requireArg(args, 1, "cell"), args.length > 2 ? Integer.parseInt(args[2]) : 3);
            default -> usage();
        }
    }

    /** A scripted two-minute story for presentations. */
    static void demo() throws Exception {
        log("Simulating " + AREAS.size() * PHONES_PER_AREA + " phones across Nairobi against " + server);
        heartbeatAll();

        Area kilimani = area("Kilimani");
        log("Power drops in " + kilimani.name() + ". Phones notice one by one.");
        loseGradually(cellOf(kilimani), 0, 5, 4);

        pause(15);
        Area southB = area("South B");
        log("A single phone in " + southB.name() + " loses power. Shows as suspected only.");
        lose(cellOf(southB), 0, "HIGH");

        pause(15);
        log("More of " + southB.name() + " goes dark. Now confirmed.");
        loseGradually(cellOf(southB), 1, 4, 3);

        pause(25);
        log("Power is back in " + kilimani.name() + ".");
        restore(cellOf(kilimani));

        pause(20);
        log("Power is back in " + southB.name() + ".");
        restore(cellOf(southB));
        log("Demo finished. Check the 'Last 24 hours' tab for the history.");
    }

    /** Adds simulated phones to a cell, for example the one your real phone is in, and cuts their power. */
    static void join(String cell, int count) throws Exception {
        log("Adding " + count + " simulated phones to " + cell + " and cutting their power");
        List<String> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            events.add(event(deviceId(cell, 100 + i), "HEARTBEAT", cell, null, Instant.now().minusSeconds(300)));
        }
        post(events);
        for (int i = 0; i < count; i++) {
            // Always high confidence here so the demo is predictable.
            lose(cell, 100 + i, "HIGH");
            if (i < count - 1) {
                pause(3);
            }
        }
    }

    static void restore(String cell) throws Exception {
        restore(cell, 0);
    }

    /** Restores the built-in phones of a known area, plus any phones added to the cell with join. */
    static void restore(String cell, int joined) throws Exception {
        List<String> events = new ArrayList<>();
        boolean knownArea = AREAS.stream().anyMatch(a -> cellOf(a).equals(cell));
        if (knownArea) {
            for (int i = 0; i < PHONES_PER_AREA; i++) {
                events.add(event(deviceId(cell, i), "POWER_RESTORED", cell, null, Instant.now()));
            }
        }
        for (int i = 100; i < 100 + joined; i++) {
            events.add(event(deviceId(cell, i), "POWER_RESTORED", cell, null, Instant.now()));
        }
        if (events.isEmpty()) {
            log("No simulated phones to restore in " + cell);
            return;
        }
        post(events);
        log("Restored power to simulated phones in " + cell);
    }

    /** Keeps going until stopped: random outages appear and clear across the city. */
    static void randomOutages() throws Exception {
        heartbeatAll();
        log("Random outages running. Press Ctrl+C to stop.");
        while (true) {
            Area area = AREAS.get(random.nextInt(AREAS.size()));
            String cell = cellOf(area);
            int phones = 1 + random.nextInt(PHONES_PER_AREA);
            log(area.name() + " (" + cell + "): " + phones + " phones lose power");
            loseGradually(cell, 0, phones, 2);
            int outageSeconds = 20 + random.nextInt(60);
            pause(outageSeconds);
            restore(cell);
            pause(5 + random.nextInt(15));
        }
    }

    static void heartbeatAll() throws Exception {
        List<String> events = new ArrayList<>();
        for (Area area : AREAS) {
            String cell = cellOf(area);
            for (int i = 0; i < PHONES_PER_AREA; i++) {
                events.add(event(deviceId(cell, i), "HEARTBEAT", cell, null, Instant.now().minusSeconds(120)));
            }
        }
        for (int from = 0; from < events.size(); from += 50) {
            post(events.subList(from, Math.min(from + 50, events.size())));
        }
        log("Sent check-ins for " + events.size() + " phones");
    }

    static void loseGradually(String cell, int firstIndex, int count, int secondsBetween) throws Exception {
        for (int i = 0; i < count; i++) {
            lose(cell, firstIndex + i, random.nextInt(5) == 0 ? "LOW" : "HIGH");
            if (i < count - 1) {
                pause(secondsBetween);
            }
        }
    }

    static void lose(String cell, int index, String confidence) throws Exception {
        post(List.of(event(deviceId(cell, index), "POWER_LOST", cell, confidence, Instant.now())));
        log("  phone " + index + " in " + cell + " lost power (" + confidence.toLowerCase(Locale.ROOT) + " confidence)");
    }

    static String event(String deviceId, String type, String cell, String confidence, Instant at) {
        return """
                {"eventId":"%s","deviceId":"%s","type":"%s","cell":"%s","confidence":%s,"occurredAt":"%s"}"""
                .formatted(UUID.randomUUID(), deviceId, type, cell,
                        confidence == null ? "null" : "\"" + confidence + "\"", at);
    }

    static void post(List<String> events) throws Exception {
        String body = "{\"events\":[" + String.join(",", events) + "]}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(server + "/v1/events"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 202) {
            throw new IllegalStateException("Server returned " + response.statusCode() + ": " + response.body());
        }
    }

    static String deviceId(String cell, int index) {
        return "sim-" + cell + "-" + index;
    }

    static String cellOf(Area area) {
        return geohash(area.lat(), area.lon(), 6);
    }

    static Area area(String name) {
        return AREAS.stream().filter(a -> a.name().equals(name)).findFirst().orElseThrow();
    }

    static String geohash(double lat, double lon, int precision) {
        double minLat = -90, maxLat = 90, minLon = -180, maxLon = 180;
        StringBuilder hash = new StringBuilder();
        boolean even = true;
        int bit = 0;
        int index = 0;
        while (hash.length() < precision) {
            if (even) {
                double mid = (minLon + maxLon) / 2;
                if (lon >= mid) {
                    index = index * 2 + 1;
                    minLon = mid;
                } else {
                    index = index * 2;
                    maxLon = mid;
                }
            } else {
                double mid = (minLat + maxLat) / 2;
                if (lat >= mid) {
                    index = index * 2 + 1;
                    minLat = mid;
                } else {
                    index = index * 2;
                    maxLat = mid;
                }
            }
            even = !even;
            if (++bit == 5) {
                hash.append(BASE32.charAt(index));
                bit = 0;
                index = 0;
            }
        }
        return hash.toString();
    }

    static String requireArg(String[] args, int index, String name) {
        if (args.length <= index) {
            usage();
            System.exit(1);
        }
        return args[index];
    }

    static void pause(int seconds) throws InterruptedException {
        Thread.sleep(seconds * 1000L);
    }

    static void log(String message) {
        System.out.printf("%tT  %s%n", new java.util.Date(), message);
    }

    static void usage() {
        System.out.println("""
                Usage: java tools/simulator/Simulator.java <command>

                  demo               scripted two-minute story across Nairobi
                  random             random outages until you stop it
                  heartbeats         register the simulated phones only
                  join <cell> [n]    add n phones (default 3) to a cell and cut their power
                  restore <cell> [n] bring power back to simulated phones in a cell
                                     (n is how many you added with join, default 3)

                Set GRIDPULSE_URL to use a server other than http://localhost:8080
                """);
    }
}
