package io.gridpulse.outage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/outages")
@Tag(name = "Outages", description = "Outages detected from phone reports")
public class OutageController {

    private final OutageRepository outages;
    private final Clock clock;

    public OutageController(OutageRepository outages, Clock clock) {
        this.outages = outages;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Outages happening now, optionally limited to a map area")
    public List<OutageView> current(
            @Parameter(description = "south,west,north,east in degrees, for example -1.45,36.65,-1.15,37.05")
            @RequestParam(required = false) String bbox) {
        if (bbox == null || bbox.isBlank()) {
            return outages.findOpen();
        }
        double[] box = parseBbox(bbox);
        return outages.findOpenWithin(box[0], box[1], box[2], box[3]);
    }

    @GetMapping("/history")
    @Operation(summary = "Outages that were open at any point in the last few hours")
    public List<OutageView> history(@RequestParam(defaultValue = "24") @Min(1) @Max(168) int hours) {
        return outages.findSince(clock.instant().minus(Duration.ofHours(hours)));
    }

    private static double[] parseBbox(String bbox) {
        String[] parts = bbox.split(",");
        if (parts.length != 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bbox needs four numbers: south,west,north,east");
        }
        double[] values = new double[4];
        try {
            for (int i = 0; i < 4; i++) {
                values[i] = Double.parseDouble(parts[i].trim());
            }
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bbox values must be numbers");
        }
        if (values[0] > values[2] || values[1] > values[3]) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bbox must be south,west,north,east");
        }
        return values;
    }
}
