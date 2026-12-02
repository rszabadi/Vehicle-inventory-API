package rszabadi.swiss;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record VehicleRequest(
        @NotBlank @Size(max = 255) String brand,
        @NotBlank @Size(max = 255) String model,
        @Min(1950) @Max(2100) int year,
        @PositiveOrZero int km,
        @Positive int price,
        VehicleStatus status) {
}