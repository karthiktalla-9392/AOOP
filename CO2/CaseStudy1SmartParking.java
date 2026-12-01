import java.util.*;

/**
 * Case Study 1: Smart Parking Management System - Design by Contract
 * Aligned with Case_Study_1.pdf (preconditions, postconditions, invariants,
 * FirstFit, BestFit, ZoneBased, contract tests and a saboteur).
 *
 * Compile: javac CaseStudy1SmartParking.java
 * Run:     java CaseStudy1SmartParking
 */
public class CaseStudy1SmartParking {
    enum VehicleType { CAR, MOTORCYCLE, TRUCK, ELECTRIC }

    record Vehicle(String registration, VehicleType type, boolean accessibilityEligible,
                   String preferredZone) {
        Vehicle {
            if (registration == null || registration.isBlank())
                throw new IllegalArgumentException("Vehicle registration is required");
            Objects.requireNonNull(type, "Vehicle type is required");
            if (preferredZone == null || preferredZone.isBlank())
                throw new IllegalArgumentException("Preferred zone is required");
        }
    }

    static final class ParkingSpace {
        private final String id;
        private final VehicleType permittedType;
        private final String zone;
        private final boolean accessible;
        private final boolean charging;
        private Vehicle occupiedBy;

        ParkingSpace(String id, VehicleType permittedType, String zone,
                     boolean accessible, boolean charging) {
            if (id == null || id.isBlank() || zone == null || zone.isBlank())
                throw new IllegalArgumentException("Space ID and zone are required");
            this.id = id;
            this.permittedType = Objects.requireNonNull(permittedType);
            this.zone = zone;
            this.accessible = accessible;
            this.charging = charging;
        }

        String id() { return id; }
        VehicleType permittedType() { return permittedType; }
        String zone() { return zone; }
        boolean accessible() { return accessible; }
        boolean charging() { return charging; }
        boolean isOccupied() { return occupiedBy != null; }
        Optional<Vehicle> occupant() { return Optional.ofNullable(occupiedBy); }

        boolean isCompatibleWith(Vehicle vehicle) {
            boolean typeMatches = permittedType == vehicle.type()
                    || (permittedType == VehicleType.CAR && vehicle.type() == VehicleType.ELECTRIC);
            boolean accessMatches = !accessible || vehicle.accessibilityEligible();
            boolean chargingMatches = vehicle.type() != VehicleType.ELECTRIC || charging;
            return typeMatches && accessMatches && chargingMatches;
        }

        private void occupy(Vehicle vehicle) {
            if (isOccupied()) throw new IllegalStateException("Space is already occupied");
            occupiedBy = vehicle;
        }
        private void vacate() { occupiedBy = null; }
    }

    record ParkingAllocation(String allocationId, Vehicle vehicle, ParkingSpace space) {
        ParkingAllocation {
            Objects.requireNonNull(allocationId);
            Objects.requireNonNull(vehicle);
            Objects.requireNonNull(space);
        }
    }

    /**
     * Contract:
     * Precondition: vehicle is non-null and contains valid vehicle data.
     * Postcondition: success returns an allocation for one compatible free space;
     *                failure returns Optional.empty() and changes no allocation.
     * Invariants: one vehicle has at most one active allocation and one space has
     *             at most one vehicle.
     */
    interface SpotAllocator {
        Optional<ParkingAllocation> allocate(Vehicle vehicle);
        boolean release(String vehicleRegistration);
        List<ParkingAllocation> activeAllocations();
    }

    abstract static class AbstractSpotAllocator implements SpotAllocator {
        protected final List<ParkingSpace> spaces;
        protected final Map<String, ParkingAllocation> byVehicle = new LinkedHashMap<>();
        private int nextAllocation = 1;

        AbstractSpotAllocator(List<ParkingSpace> spaces) {
            this.spaces = new ArrayList<>(Objects.requireNonNull(spaces));
            Set<String> ids = new HashSet<>();
            for (ParkingSpace space : this.spaces) {
                if (!ids.add(space.id())) throw new IllegalArgumentException("Duplicate parking space ID");
            }
        }

        protected abstract List<ParkingSpace> orderedCandidates(Vehicle vehicle);

        @Override public synchronized Optional<ParkingAllocation> allocate(Vehicle vehicle) {
            Objects.requireNonNull(vehicle, "Vehicle cannot be null");
            if (byVehicle.containsKey(vehicle.registration()))
                throw new IllegalArgumentException("Vehicle already has an active allocation");

            for (ParkingSpace space : orderedCandidates(vehicle)) {
                if (!space.isOccupied() && space.isCompatibleWith(vehicle)) {
                    space.occupy(vehicle);
                    ParkingAllocation allocation = new ParkingAllocation(
                            "ALLOC-" + nextAllocation++, vehicle, space);
                    byVehicle.put(vehicle.registration(), allocation);
                    return Optional.of(allocation);
                }
            }
            return Optional.empty();
        }

        @Override public synchronized boolean release(String registration) {
            if (registration == null || registration.isBlank()) return false;
            ParkingAllocation allocation = byVehicle.remove(registration);
            if (allocation == null) return false;
            allocation.space().vacate();
            return true;
        }

        @Override public synchronized List<ParkingAllocation> activeAllocations() {
            return List.copyOf(byVehicle.values());
        }

        synchronized long availableCount() {
            return spaces.stream().filter(s -> !s.isOccupied()).count();
        }
    }

    static final class FirstFitSpotAllocator extends AbstractSpotAllocator {
        FirstFitSpotAllocator(List<ParkingSpace> spaces) { super(spaces); }
        protected List<ParkingSpace> orderedCandidates(Vehicle v) { return spaces; }
    }

    static final class BestFitSpotAllocator extends AbstractSpotAllocator {
        BestFitSpotAllocator(List<ParkingSpace> spaces) { super(spaces); }
        protected List<ParkingSpace> orderedCandidates(Vehicle v) {
            List<ParkingSpace> result = new ArrayList<>(spaces);
            // Prefer a space with the fewest extra facilities while preserving compatibility.
            result.sort(Comparator.comparingInt(s ->
                    (s.accessible() ? 1 : 0) + (s.charging() ? 1 : 0)));
            return result;
        }
    }

    static final class ZoneBasedSpotAllocator extends AbstractSpotAllocator {
        ZoneBasedSpotAllocator(List<ParkingSpace> spaces) { super(spaces); }
        protected List<ParkingSpace> orderedCandidates(Vehicle v) {
            List<ParkingSpace> result = new ArrayList<>(spaces);
            result.sort(Comparator.comparing((ParkingSpace s) ->
                    !s.zone().equals(v.preferredZone())));
            return result;
        }
    }

    /** Deliberately faulty implementation used to prove that the tests detect violations. */
    static final class SaboteurSpotAllocator implements SpotAllocator {
        private final ParkingSpace fabricated =
                new ParkingSpace("FAKE", VehicleType.CAR, "A", false, false);
        public Optional<ParkingAllocation> allocate(Vehicle v) {
            return Optional.of(new ParkingAllocation("FAKE-ALLOC", v, fabricated));
        }
        public boolean release(String registration) { return false; }
        public List<ParkingAllocation> activeAllocations() { return List.of(); }
    }

    static void contractTest(SpotAllocator allocator, List<ParkingSpace> spaces) {
        Vehicle car = new Vehicle("TEST-100", VehicleType.CAR, false, "A");
        long before = spaces.stream().filter(s -> !s.isOccupied()).count();
        Optional<ParkingAllocation> result = allocator.allocate(car);

        if (result.isPresent()) {
            ParkingAllocation a = result.get();
            if (!a.space().isOccupied()) throw new AssertionError("Allocated space must be occupied");
            if (!a.space().isCompatibleWith(car)) throw new AssertionError("Allocated space is incompatible");
            if (spaces.stream().noneMatch(s -> s == a.space()))
                throw new AssertionError("Allocation must refer to a real configured space");
            if (allocator.activeAllocations().size() != 1)
                throw new AssertionError("Exactly one active allocation expected");
            try {
                allocator.allocate(car);
                throw new AssertionError("Duplicate vehicle allocation was accepted");
            } catch (IllegalArgumentException expected) { }
            if (!allocator.release(car.registration()))
                throw new AssertionError("Release should succeed");
        } else {
            long after = spaces.stream().filter(s -> !s.isOccupied()).count();
            if (after != before) throw new AssertionError("Failed allocation changed state");
        }

        try {
            allocator.allocate(null);
            throw new AssertionError("Null vehicle was accepted");
        } catch (NullPointerException expected) { }
    }

    private static List<ParkingSpace> createSpaces() {
        return new ArrayList<>(List.of(
                new ParkingSpace("P-01", VehicleType.CAR, "A", false, false),
                new ParkingSpace("P-02", VehicleType.ELECTRIC, "B", false, true),
                new ParkingSpace("P-03", VehicleType.CAR, "A", true, false),
                new ParkingSpace("P-04", VehicleType.MOTORCYCLE, "C", false, false),
                new ParkingSpace("P-05", VehicleType.TRUCK, "B", false, false)
        ));
    }

    public static void main(String[] args) {
        for (int i = 0; i < 3; i++) {
            List<ParkingSpace> spaces = createSpaces();
            SpotAllocator allocator = switch (i) {
                case 0 -> new FirstFitSpotAllocator(spaces);
                case 1 -> new BestFitSpotAllocator(spaces);
                default -> new ZoneBasedSpotAllocator(spaces);
            };
            contractTest(allocator, spaces);
            System.out.println(allocator.getClass().getSimpleName() + ": contract tests passed");
        }

        List<ParkingSpace> spaces = createSpaces();
        try {
            contractTest(new SaboteurSpotAllocator(), spaces);
            System.out.println("Saboteur was not detected (unexpected).");
        } catch (AssertionError e) {
            System.out.println("Saboteur detected: " + e.getMessage());
        }
    }
}
