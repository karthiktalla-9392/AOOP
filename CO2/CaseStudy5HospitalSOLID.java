import java.util.*;

/**
 * Case Study 5: Hospital Management System - Cost of Change and SOLID Principles
 * Aligned with Case_Study_5.pdf: SRP, OCP, LSP, ISP, DIP and
 * Strategy, Factory, Observer and Repository patterns.
 *
 * Compile: javac CaseStudy5HospitalSOLID.java
 * Run:     java CaseStudy5HospitalSOLID
 */
public class CaseStudy5HospitalSOLID {
    record Patient(String id, String name) {
        Patient {
            if (id == null || id.isBlank() || name == null || name.isBlank())
                throw new IllegalArgumentException("Patient ID and name are required");
        }
    }
    record Appointment(String id, Patient patient, String department,
                       String doctor, String dateTime) { }
    record Charge(String description, double amount) {
        Charge {
            if (description == null || description.isBlank()
                    || !Double.isFinite(amount) || amount <= 0)
                throw new IllegalArgumentException("Charge must have a description and positive amount");
        }
    }
    record Invoice(String id, String patientId, double total, String paymentStatus) { }
    record DiagnosticReport(String patientId, String testName, String result) { }

    // Repository pattern: persistence is accessed through an abstraction.
    interface PatientRepository {
        void save(Patient patient);
        Optional<Patient> findById(String id);
    }
    static final class InMemoryPatientRepository implements PatientRepository {
        private final Map<String, Patient> data = new HashMap<>();
        public void save(Patient patient) {
            if (data.putIfAbsent(patient.id(), patient) != null)
                throw new IllegalArgumentException("Patient already exists");
        }
        public Optional<Patient> findById(String id) {
            return Optional.ofNullable(data.get(id));
        }
    }

    // SRP: validation, persistence and registration workflow have separate responsibilities.
    static final class PatientValidator {
        Patient validate(String id, String name) { return new Patient(id, name); }
    }
    static final class RegistrationService {
        private final PatientValidator validator;
        private final PatientRepository repository;
        RegistrationService(PatientValidator validator, PatientRepository repository) {
            this.validator = Objects.requireNonNull(validator);
            this.repository = Objects.requireNonNull(repository);
        }
        Patient register(String id, String name) {
            Patient patient = validator.validate(id, name);
            repository.save(patient);
            return patient;
        }
    }

    // Small capability interfaces demonstrate ISP.
    interface AppointmentBookable {
        Appointment book(Patient patient, String department, String doctor, String dateTime);
    }
    interface InvoiceCalculable {
        double calculateTotal(List<Charge> charges);
    }
    interface PaymentProcessable {
        String pay(double amount);
    }
    interface TestOrderable {
        String orderTest(Patient patient, String testName);
    }
    interface ReportGeneratable {
        DiagnosticReport generateReport(Patient patient, String testName);
    }
    interface ImageBased { String processImage(String imageReference); }
    interface SampleBased { String processSample(String sampleReference); }

    // OCP + Strategy: new payment methods can be added by implementing PaymentProcessable.
    static final class CardPayment implements PaymentProcessable {
        public String pay(double amount) { return "CARD payment completed: " + amount; }
    }
    static final class UpiPayment implements PaymentProcessable {
        public String pay(double amount) { return "UPI payment completed: " + amount; }
    }
    static final class InsurancePayment implements PaymentProcessable {
        public String pay(double amount) { return "INSURANCE claim submitted: " + amount; }
    }

    // Factory pattern: selects a payment strategy from a validated method name.
    static final class PaymentFactory {
        static PaymentProcessable create(String method) {
            if (method == null) throw new IllegalArgumentException("Payment method required");
            return switch (method.toLowerCase(Locale.ROOT)) {
                case "card" -> new CardPayment();
                case "upi" -> new UpiPayment();
                case "insurance" -> new InsurancePayment();
                default -> throw new IllegalArgumentException("Unsupported payment method: " + method);
            };
        }
    }

    static final class StandardInvoiceCalculator implements InvoiceCalculable {
        public double calculateTotal(List<Charge> charges) {
            return charges.stream().mapToDouble(Charge::amount).sum();
        }
    }

    static final class BillingService {
        private final InvoiceCalculable calculator;
        private final PaymentProcessable payment;
        private int nextInvoice = 1;
        BillingService(InvoiceCalculable calculator, PaymentProcessable payment) {
            this.calculator = Objects.requireNonNull(calculator);
            this.payment = Objects.requireNonNull(payment);
        }
        Invoice settle(Patient patient, List<Charge> charges) {
            double total = calculator.calculateTotal(charges);
            if (total <= 0) throw new IllegalArgumentException("Invoice total must be positive");
            String status = payment.pay(total);
            return new Invoice("INV-" + nextInvoice++, patient.id(), total, status);
        }
    }

    static final class AppointmentService implements AppointmentBookable {
        private int nextId = 1;
        public Appointment book(Patient patient, String department, String doctor, String dateTime) {
            Objects.requireNonNull(patient);
            if (department == null || department.isBlank() || doctor == null || doctor.isBlank()
                    || dateTime == null || dateTime.isBlank())
                throw new IllegalArgumentException("Appointment details are required");
            return new Appointment("APT-" + nextId++, patient, department, doctor, dateTime);
        }
    }

    // Observer pattern: services publish events; listeners react independently.
    interface AppointmentObserver { void onAppointmentEvent(String event); }
    static final class AppointmentEventPublisher {
        private final List<AppointmentObserver> observers = new ArrayList<>();
        void subscribe(AppointmentObserver observer) { observers.add(Objects.requireNonNull(observer)); }
        void publish(String event) { observers.forEach(o -> o.onAppointmentEvent(event)); }
    }

    // Separate diagnostic capabilities: lab service is sample-based; MRI is image-based.
    static final class LaboratoryDiagnosticService implements TestOrderable, ReportGeneratable, SampleBased {
        public String orderTest(Patient patient, String testName) {
            return "LAB-ORDER-" + patient.id() + "-" + testName;
        }
        public String processSample(String sampleReference) {
            return "Sample processed: " + sampleReference;
        }
        public DiagnosticReport generateReport(Patient patient, String testName) {
            return new DiagnosticReport(patient.id(), testName, "Laboratory report generated");
        }
    }

    static final class MriDiagnosticService implements TestOrderable, ReportGeneratable, ImageBased {
        public String orderTest(Patient patient, String testName) {
            return "MRI-ORDER-" + patient.id() + "-" + testName;
        }
        public String processImage(String imageReference) {
            return "Image processed: " + imageReference;
        }
        public DiagnosticReport generateReport(Patient patient, String testName) {
            return new DiagnosticReport(patient.id(), testName, "MRI report generated");
        }
    }

    // Factory pattern for diagnostic services.
    static final class DiagnosticFactory {
        static ReportGeneratable create(String type) {
            return switch (type.toLowerCase(Locale.ROOT)) {
                case "lab" -> new LaboratoryDiagnosticService();
                case "mri" -> new MriDiagnosticService();
                default -> throw new IllegalArgumentException("Unknown diagnostic service: " + type);
            };
        }
    }

    public static void main(String[] args) {
        PatientRepository repository = new InMemoryPatientRepository();
        RegistrationService registration = new RegistrationService(new PatientValidator(), repository);
        Patient patient = registration.register("P-101", "Sample Patient");
        System.out.println("Patient registered: " + repository.findById("P-101").orElseThrow());

        AppointmentEventPublisher publisher = new AppointmentEventPublisher();
        publisher.subscribe(event -> System.out.println("SMS notification: " + event));
        publisher.subscribe(event -> System.out.println("Email notification: " + event));

        AppointmentBookable appointmentService = new AppointmentService();
        Appointment appointment = appointmentService.book(
                patient, "Cardiology", "Dr. Rao", "2026-12-05 10:30");
        publisher.publish("Appointment booked: " + appointment.id());

        PaymentProcessable payment = PaymentFactory.create("upi");
        BillingService billing = new BillingService(new StandardInvoiceCalculator(), payment);
        Invoice invoice = billing.settle(patient, List.of(
                new Charge("Consultation", 500), new Charge("ECG", 800)));
        System.out.println("Invoice: " + invoice);

        ReportGeneratable lab = DiagnosticFactory.create("lab");
        ReportGeneratable mri = DiagnosticFactory.create("mri");
        System.out.println("Lab report: " + lab.generateReport(patient, "Blood Test"));
        System.out.println("MRI report: " + mri.generateReport(patient, "Brain Scan"));

        System.out.println("Hospital workflow completed using SOLID principles and design patterns.");
    }
}
