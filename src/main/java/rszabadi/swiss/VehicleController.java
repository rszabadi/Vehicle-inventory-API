package rszabadi.swiss;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Vehicles")
@RestController
public class VehicleController {

    static final String TOTAL_COUNT_HEADER = "X-Total-Count";
    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORT_FIELDS =
            Set.of("id", "brand", "model", "year", "km", "price", "status");

    private final VehicleRepository repository;
    private final VehicleDocumentRepository documents;

    public VehicleController(VehicleRepository repository, VehicleDocumentRepository documents) {
        this.repository = repository;
        this.documents = documents;
    }

    @Operation(summary = "List vehicles, optionally filtered, sorted and paged",
            description = "Without page or size every vehicle is returned. With either one the list is paged "
                    + "(page starts at 0, size defaults to 20, at most 100). "
                    + "The total number of matching vehicles is in the X-Total-Count header.")
    @GetMapping("/vehicles")
    public ResponseEntity<List<VehicleResponse>> list(
            @RequestParam(required = false) VehicleStatus status,
            @Parameter(description = "Page number, starting at 0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, 1 to 100 (default 20 once paging is used)")
            @RequestParam(required = false) Integer size,
            @Parameter(description = "Field and optional direction, for example price,desc. "
                    + "Fields: id, brand, model, year, km, price, status")
            @RequestParam(required = false) String sort) {
        Pageable pageable = pageable(page, size, parseSort(sort));
        Page<Vehicle> found = (status == null)
                ? repository.findAll(pageable)
                : repository.findByStatus(status, pageable);
        Map<Long, Integer> received = receivedCounts();
        List<VehicleResponse> body = found.stream()
                .map(v -> VehicleResponse.from(v, received.getOrDefault(v.getId(), 0)))
                .toList();
        return ResponseEntity.ok()
                .header(TOTAL_COUNT_HEADER, String.valueOf(found.getTotalElements()))
                .body(body);
    }

    @Operation(summary = "Create a vehicle")
    @PostMapping("/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse create(@Valid @RequestBody VehicleRequest request) {
        Vehicle vehicle = new Vehicle();
        apply(vehicle, request);
        return response(repository.save(vehicle));
    }

    @Operation(summary = "Get a vehicle by id")
    @GetMapping("/vehicles/{id}")
    public VehicleResponse get(@PathVariable Long id) {
        return response(find(id));
    }

    @Operation(summary = "Update a vehicle")
    @PutMapping("/vehicles/{id}")
    public VehicleResponse update(@PathVariable Long id, @Valid @RequestBody VehicleRequest request) {
        Vehicle vehicle = find(id);
        apply(vehicle, request);
        return response(repository.save(vehicle));
    }

    @Operation(summary = "Delete a vehicle")
    @DeleteMapping("/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        repository.deleteById(id);
    }

    private static Pageable pageable(Integer page, Integer size, Sort sort) {
        if (page == null && size == null) {
            return Pageable.unpaged(sort);
        }
        if (page != null && page < 0) {
            throw badRequest("page must be 0 or more");
        }
        if (size != null && (size < 1 || size > MAX_PAGE_SIZE)) {
            throw badRequest("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page == null ? 0 : page, size == null ? DEFAULT_PAGE_SIZE : size, sort);
    }

    /** "price" or "price,desc"; only whitelisted fields, and id as tie-breaker so pages never overlap. */
    private static Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by("id");
        }
        String[] parts = sort.split(",", -1);
        String field = parts[0].trim();
        if (parts.length > 2 || !SORT_FIELDS.contains(field)) {
            throw badRequest("sort must be a field (" + String.join(", ", SORT_FIELDS.stream().sorted().toList())
                    + ") optionally followed by ,asc or ,desc");
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            direction = switch (parts[1].trim().toLowerCase()) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw badRequest("sort direction must be asc or desc");
            };
        }
        Sort byField = Sort.by(direction, field);
        return field.equals("id") ? byField : byField.and(Sort.by("id"));
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private Vehicle find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private VehicleResponse response(Vehicle vehicle) {
        int received = (int) documents.countByVehicleIdAndStatus(vehicle.getId(), DocumentStatus.RECEIVED);
        return VehicleResponse.from(vehicle, received);
    }

    private Map<Long, Integer> receivedCounts() {
        return documents.countPerVehicle(DocumentStatus.RECEIVED).stream()
                .collect(Collectors.toMap(
                        VehicleDocumentRepository.ReceivedCount::getVehicleId,
                        c -> c.getReceived().intValue()));
    }

    private void apply(Vehicle vehicle, VehicleRequest request) {
        vehicle.setBrand(request.brand());
        vehicle.setModel(request.model());
        vehicle.setYear(request.year());
        vehicle.setKm(request.km());
        vehicle.setPrice(request.price());
        if (request.status() != null) {
            vehicle.setStatus(request.status());
        }
    }
}