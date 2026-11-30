package server;

import common.DataTransfer.ReportMode;
import common.DataTransfer.ReportRequest;
import common.DataTransfer.ReportResult;
import common.LogType;
import common.Role;
import common.ServiceException;
import common.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the sales reports. The test database has branch 1 (Tel Aviv) and branch 2 (Haifa),
 * and products 1 (Cotton T-Shirt, Tops), 2 (Slim Jeans, Pants), 3 (Sneakers, Shoes).
 * Each test starts with three sales: Tel Aviv sold 2 T-Shirts and 1 Jeans, Haifa sold 3 T-Shirts.
 */
class ReportServiceTest {

    private final User manager = new User("moshe", Role.SHIFT_MANAGER, "Tel Aviv");
    private final User cashier = new User("dana", Role.CASHIER, "Tel Aviv");
    private ReportService service;

    @BeforeAll
    static void useATemporaryDataFolder() {
        TestEnv.init();
    }

    @BeforeEach
    void createServiceWithThreeSales() {
        Database db = new Database();
        db.addSale(1, 1, 2, 179.80, LocalDateTime.of(2026, 1, 5, 10, 0));
        db.addSale(1, 2, 1, 199.00, LocalDateTime.of(2026, 1, 6, 11, 0));
        db.addSale(2, 1, 3, 269.70, LocalDateTime.of(2026, 1, 5, 12, 0));
        service = new ReportService(db);
    }

    /** A report request with no product or category chosen (= all of them). */
    private ReportRequest request(ReportMode mode, int branchId, LocalDate date) {
        return new ReportRequest(mode, branchId, date, new ArrayList<>(), new ArrayList<>());
    }

    /**
     * All the report lines as one text, so a test can check what it contains.
     * The report is a table whose columns are padded with spaces. Here every run of spaces becomes one space,
     * so a test checks the values ("Tel Aviv 2 3") and not the exact width of each column.
     */
    private String text(ReportResult report) {
        return String.join("\n", report.lines()).replaceAll(" {2,}", " ");
    }

    @Test
    void byBranchForTheWholeNetworkShowsEveryBranchAndATotal() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_BRANCH, 0, null));

        assertTrue(text(report).contains("Tel Aviv 2 3 "));
        assertTrue(text(report).contains("Haifa 1 3 "));
        assertTrue(text(report).contains("TOTAL 3 6 "));
    }

    @Test
    void byBranchForOneBranchShowsOnlyThatBranch() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_BRANCH, 2, null));

        assertTrue(text(report).contains("Haifa"));
        assertFalse(text(report).contains("Tel Aviv"));
        assertFalse(text(report).contains("TOTAL"));
    }

    @Test
    void aDateKeepsOnlyTheSalesOfThatDay() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_BRANCH, 0, LocalDate.of(2026, 1, 6)));

        assertTrue(text(report).contains("Tel Aviv 1 1 "));
        assertTrue(text(report).contains("Haifa 0 0 "));
    }

    @Test
    void byProductListsEveryProductWhenNoneAreChosen() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_PRODUCT, 0, null));

        assertTrue(text(report).contains("Cotton T-Shirt Tops 5 "));
        assertTrue(text(report).contains("Slim Jeans Pants 1 "));
        assertTrue(text(report).contains("Sneakers Shoes 0 "));
    }

    @Test
    void byProductListsOnlyTheChosenProducts() {
        List<Integer> chosen = new ArrayList<>();
        chosen.add(2);
        ReportRequest request = new ReportRequest(ReportMode.BY_PRODUCT, 0, null, chosen, new ArrayList<>());

        ReportResult report = service.generate(manager, request);

        assertTrue(text(report).contains("Slim Jeans"));
        assertFalse(text(report).contains("Cotton T-Shirt"));
    }

    @Test
    void byCategoryIgnoresUpperAndLowerCase() {
        List<String> chosen = new ArrayList<>();
        chosen.add("tops");
        ReportRequest request = new ReportRequest(ReportMode.BY_CATEGORY, 0, null, new ArrayList<>(), chosen);

        ReportResult report = service.generate(manager, request);

        assertTrue(text(report).contains("Tops 5 "));
    }

    @Test
    void anUnknownProductIsRefused() {
        List<Integer> chosen = new ArrayList<>();
        chosen.add(99);
        ReportRequest request = new ReportRequest(ReportMode.BY_PRODUCT, 0, null, chosen, new ArrayList<>());

        assertThrows(ServiceException.class, () -> service.generate(manager, request));
    }

    @Test
    void anUnknownCategoryIsRefused() {
        List<String> chosen = new ArrayList<>();
        chosen.add("Hats");
        ReportRequest request = new ReportRequest(ReportMode.BY_CATEGORY, 0, null, new ArrayList<>(), chosen);

        assertThrows(ServiceException.class, () -> service.generate(manager, request));
    }

    @Test
    void anUnknownBranchIsRefused() {
        assertThrows(ServiceException.class, () -> service.generate(manager, request(ReportMode.BY_BRANCH, 77, null)));
    }

    @Test
    void aCashierMakingAReportByBranchSeesOnlyHisOwnBranch() {
        ReportResult report = service.generate(cashier, request(ReportMode.BY_BRANCH, 0, null));

        assertTrue(text(report).contains("Scope : Branch Tel Aviv"));
        assertFalse(text(report).contains("Haifa"));
    }

    @Test
    void aSalespersonAskingForAnotherBranchSeesOnlyHisOwnBranch() {
        User salesperson = new User("avi", Role.SALESPERSON, "Haifa");

        ReportResult report = service.generate(salesperson, request(ReportMode.BY_BRANCH, 1, null));

        assertTrue(text(report).contains("Scope : Branch Haifa"));
        assertFalse(text(report).contains("Tel Aviv"));
    }

    @Test
    void aCashierMakingAReportByProductSeesOnlyHisOwnBranch() {
        ReportResult report = service.generate(cashier, request(ReportMode.BY_PRODUCT, 0, null));

        assertTrue(text(report).contains("Scope : Branch Tel Aviv"));
        assertTrue(text(report).contains("Cotton T-Shirt Tops 2 "));
    }

    @Test
    void aSalespersonMakingAReportByCategorySeesOnlyHisOwnBranch() {
        User salesperson = new User("avi", Role.SALESPERSON, "Haifa");

        ReportResult report = service.generate(salesperson, request(ReportMode.BY_CATEGORY, 1, null));

        assertTrue(text(report).contains("Scope : Branch Haifa"));
        assertTrue(text(report).contains("Tops 3 "));
    }

    @Test
    void aShiftManagerCanMakeEveryReportForTheWholeNetwork() {
        ReportResult byBranch = service.generate(manager, request(ReportMode.BY_BRANCH, 0, null));
        ReportResult byProduct = service.generate(manager, request(ReportMode.BY_PRODUCT, 0, null));
        ReportResult byCategory = service.generate(manager, request(ReportMode.BY_CATEGORY, 0, null));

        assertTrue(text(byBranch).contains("TOTAL"));
        assertTrue(text(byProduct).contains("Scope : The whole network"));
        assertTrue(text(byCategory).contains("Scope : The whole network"));
    }

    @Test
    void aMissingReportTypeIsRefused() {
        assertThrows(ServiceException.class, () -> service.generate(manager, request(null, 0, null)));
    }

    @Test
    void theReportNeverShowsWhoSold() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_PRODUCT, 0, null));

        // "demo" is the employee who made every sale in this test, and must never appear.
        // moshe DOES appear, on purpose: the header names who created the report, not who sold.
        assertFalse(text(report).contains("demo"));
    }

    @Test
    void makingAReportIsWrittenToTheLog() {
        User reporter = new User("report-user", Role.SHIFT_MANAGER, "Tel Aviv");

        service.generate(reporter, request(ReportMode.BY_BRANCH, 0, null));

        boolean found = false;
        for (common.DataTransfer.LogEntry entry : LogService.getInstance().read(LogType.REPORT, 1000)) {
            if (entry.user().equals("report-user")) {
                found = true;
            }
        }
        assertTrue(found);
    }

    @Test
    void asTextStartsWithTheTitle() {
        ReportResult report = service.generate(manager, request(ReportMode.BY_BRANCH, 0, null));

        assertEquals("Sales quantity report by branch", report.title());
        assertTrue(report.asText().startsWith("Sales quantity report by branch"));
    }
}