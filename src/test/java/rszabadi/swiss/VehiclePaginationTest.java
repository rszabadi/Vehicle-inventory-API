package rszabadi.swiss;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

/**
 * The test database may already hold vehicles, so these tests seed vehicles with extreme values
 * (the highest ids, prices and years) and compare against the totals counted before seeding.
 */
@SpringBootTest
@Transactional
class VehiclePaginationTest extends SecuredApiTest {

    private static final int SEEDED = 5;
    private static final int HIGH_PRICE = 2_000_000_000;
    private static final int HIGH_YEAR = 3000;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private VehicleDocumentRepository documentRepository;

    /** Saves SEEDED vehicles with prices HIGH_PRICE+1 .. HIGH_PRICE+5, all in the same (highest) year. */
    private List<Vehicle> seed(VehicleStatus status) {
        List<Vehicle> saved = new ArrayList<>();
        for (int i = 1; i <= SEEDED; i++) {
            Vehicle v = new Vehicle();
            v.setBrand("Paging");
            v.setModel("Test " + i);
            v.setYear(HIGH_YEAR);
            v.setKm(1000);
            v.setPrice(HIGH_PRICE + i);
            v.setStatus(status);
            saved.add(vehicleRepository.save(v));
        }
        return saved;
    }

    private int idAt(List<Vehicle> vehicles, int index) {
        return vehicles.get(index).getId().intValue();
    }

    @Test
    void withoutPagingParametersEverythingIsReturned() throws Exception {
        seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        mockMvc.perform(get("/vehicles"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", String.valueOf(total)))
                .andExpect(jsonPath("$", hasSize((int) total)));
    }

    @Test
    void pagesDoNotOverlapAndCoverTheNewestVehicles() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        mockMvc.perform(get("/vehicles?sort=id,desc&size=2&page=0"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", String.valueOf(total)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)))
                .andExpect(jsonPath("$[1].id").value(idAt(seeded, 3)));
        mockMvc.perform(get("/vehicles?sort=id,desc&size=2&page=1"))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 2)))
                .andExpect(jsonPath("$[1].id").value(idAt(seeded, 1)));
        mockMvc.perform(get("/vehicles?sort=id,desc&size=2&page=2"))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 0)));
    }

    @Test
    void pageBeyondTheEndIsEmptyButStillReportsTheTotal() throws Exception {
        seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        mockMvc.perform(get("/vehicles?page=100000&size=100"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", String.valueOf(total)))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void sizeAloneStartsAtThePageZero() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);

        mockMvc.perform(get("/vehicles?sort=id,desc&size=1"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)));
    }

    @Test
    void pageAloneUsesTheDefaultSizeOf20() throws Exception {
        seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        mockMvc.perform(get("/vehicles?page=0"))
                .andExpect(jsonPath("$", hasSize((int) Math.min(total, VehicleController.DEFAULT_PAGE_SIZE))));
    }

    @Test
    void sortByPriceDescendingPutsTheMostExpensiveFirst() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);

        mockMvc.perform(get("/vehicles?sort=price,desc&size=" + SEEDED))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)))
                .andExpect(jsonPath("$[4].id").value(idAt(seeded, 0)));
    }

    @Test
    void sortWithoutDirectionIsAscending() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        // ascending, so the most expensive vehicle is on the very last page
        mockMvc.perform(get("/vehicles?sort=price&size=1&page=" + (total - 1)))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)));
    }

    @Test
    void sortingWithoutPagingStillReturnsEverything() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);
        long total = vehicleRepository.count();

        mockMvc.perform(get("/vehicles?sort=price,desc"))
                .andExpect(header().string("X-Total-Count", String.valueOf(total)))
                .andExpect(jsonPath("$", hasSize((int) total)))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)));
    }

    @Test
    void equalSortValuesAreOrderedByIdSoPagesStayStable() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);

        mockMvc.perform(get("/vehicles?sort=year,desc&size=2&page=0"))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 0)))
                .andExpect(jsonPath("$[1].id").value(idAt(seeded, 1)));
        mockMvc.perform(get("/vehicles?sort=year,desc&size=2&page=1"))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 2)))
                .andExpect(jsonPath("$[1].id").value(idAt(seeded, 3)));
        mockMvc.perform(get("/vehicles?sort=year,desc&size=2&page=2"))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 4)));
    }

    @Test
    void statusFilterAndPagingWorkTogether() throws Exception {
        long reservedBefore = vehicleRepository.findByStatus(VehicleStatus.RESERVED, Pageable.unpaged())
                .getTotalElements();
        List<Vehicle> seeded = seed(VehicleStatus.RESERVED);

        mockMvc.perform(get("/vehicles?status=RESERVED&sort=id,desc&size=2&page=1"))
                .andExpect(header().string("X-Total-Count", String.valueOf(reservedBefore + SEEDED)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(idAt(seeded, 2)))
                .andExpect(jsonPath("$[*].status").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("RESERVED"))));
    }

    @Test
    void documentCountsAreCorrectOnAPage() throws Exception {
        List<Vehicle> seeded = seed(VehicleStatus.AVAILABLE);
        VehicleDocument document = new VehicleDocument();
        document.setVehicle(seeded.get(4));
        document.setType(DocumentType.ITV_CERTIFICATE);
        document.setStatus(DocumentStatus.RECEIVED);
        documentRepository.save(document);

        mockMvc.perform(get("/vehicles?sort=id,desc&size=2"))
                .andExpect(jsonPath("$[0].documentsReceived").value(1))
                .andExpect(jsonPath("$[1].documentsReceived").value(0));
    }

    @Test
    void aViewerMayPageToo() throws Exception {
        mockMvc.perform(get("/vehicles?page=0&size=5").with(user("viewer").roles("VIEWER")))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Count"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "page=-1",
            "size=0",
            "size=-5",
            "size=101",
            "page=abc",
            "size=1.5",
            "page=99999999999",
            "sort=bogus",
            "sort=price,sideways",
            "sort=price,desc,extra",
            "sort=price;drop table vehicle",
            "sort=,desc",
            "sort=password",
            "sort=vehicle.brand",
            "status=NOPE" })
    void badPagingInputIsAnErrorNotAServerCrash(String query) throws Exception {
        mockMvc.perform(get("/vehicles?" + query))
                .andExpect(status().isBadRequest());
    }

    @Test
    void badPagingInputUsesTheProblemFormat() throws Exception {
        mockMvc.perform(get("/vehicles?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(containsString("size must be between 1 and 100")));
    }

    @Test
    void anEmptySortFallsBackToTheDefault() throws Exception {
        seed(VehicleStatus.AVAILABLE);
        int lowestId = vehicleRepository.findAll(Sort.by("id")).get(0).getId().intValue();

        mockMvc.perform(get("/vehicles?sort=&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(lowestId));
    }

    @Test
    void theLargestAllowedPageSizeWorks() throws Exception {
        mockMvc.perform(get("/vehicles?size=100"))
                .andExpect(status().isOk());
    }
}
