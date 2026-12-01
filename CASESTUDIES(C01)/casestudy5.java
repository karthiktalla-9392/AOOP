import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public class casestudy5 {
    public static void main(String[] args) {
        UserAccountRegistry users = new UserAccountRegistry();
        Instant now = Instant.now();

        Registration registration = users.register(
                new EmailAddress("Student@example.com"), Optional.empty(), Optional.empty(), now);
        registration.account().verifyEmail(registration.verificationToken(), now.plusSeconds(60));
        registration.account().ensureCanLogIn();

        System.out.println("Registered and verified: " + registration.account().email());
        System.out.println("Account status: " + registration.account().status());
    }

    static final class UserIdentifier {
        private final UUID value;

        UserIdentifier() {
            this.value = UUID.randomUUID();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof UserIdentifier && value.equals(((UserIdentifier) other).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }

        @Override
        public String toString() {
            return value.toString();
        }
    }

    static final class EmailAddress {
        private static final Pattern EMAIL_PATTERN =
                Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
        private final String value;

        EmailAddress(String value) {
            if (value == null) {
                throw new IllegalArgumentException("Email address is required.");
            }
            String normalized = value.trim().toLowerCase(Locale.ROOT);
            if (!EMAIL_PATTERN.matcher(normalized).matches()) {
                throw new IllegalArgumentException("Invalid email address.");
            }
            this.value = normalized;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EmailAddress && value.equals(((EmailAddress) other).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }

        @Override
        public String toString() {
            return value;
        }
    }

    static final class PhoneNumber {
        private final String e164;

        PhoneNumber(String input) {
            if (input == null || input.trim().isEmpty()) {
                throw new IllegalArgumentException("Phone number is required.");
            }
            String compact = input.trim().replaceAll("[\\s().-]", "");
            if (compact.startsWith("00")) {
                compact = "+" + compact.substring(2);
            }
            if (!compact.matches("\\+[1-9][0-9]{7,14}")) {
                throw new IllegalArgumentException("Phone number must be in international E.164 format.");
            }
            this.e164 = compact;
        }

        @Override
        public String toString() {
            return e164;
        }
    }

    static final class PostalAddress {
        private final String street;
        private final String city;
        private final String postalCode;
        private final String countryCode;

        PostalAddress(String street, String city, String postalCode, String countryCode) {
            this.street = required(street, "Street");
            this.city = required(city, "City");
            this.postalCode = required(postalCode, "Postal code");
            this.countryCode = required(countryCode, "Country code").toUpperCase(Locale.ROOT);
            if (!this.countryCode.matches("[A-Z]{2}")) {
                throw new IllegalArgumentException("Country code must be a two-letter ISO code.");
            }
        }

        private static String required(String value, String field) {
            if (value == null || value.trim().isEmpty()) {
                throw new IllegalArgumentException(field + " is required.");
            }
            return value.trim();
        }

        @Override
        public String toString() {
            return street + ", " + city + " " + postalCode + ", " + countryCode;
        }
    }

    enum AccountStatus {
        ACTIVE, SUSPENDED, DELETED
    }

    interface EmailVerification {
        boolean isVerified();
    }

    static final class PendingVerification implements EmailVerification {
        private final String token;
        private final Instant expiresAt;

        private PendingVerification(String token, Instant expiresAt) {
            this.token = token;
            this.expiresAt = expiresAt;
        }

        @Override
        public boolean isVerified() {
            return false;
        }
    }

    static final class Verified implements EmailVerification {
        private final Instant verifiedAt;

        private Verified(Instant verifiedAt) {
            this.verifiedAt = verifiedAt;
        }

        @Override
        public boolean isVerified() {
            return true;
        }
    }

    static final class Registration {
        private final UserAccount account;
        private final String verificationToken;

        private Registration(UserAccount account, String verificationToken) {
            this.account = account;
            this.verificationToken = verificationToken;
        }

        UserAccount account() {
            return account;
        }

        String verificationToken() {
            return verificationToken;
        }
    }

    static final class VerificationIssue {
        private final PendingVerification pending;
        private final String rawToken;

        private VerificationIssue(PendingVerification pending, String rawToken) {
            this.pending = pending;
            this.rawToken = rawToken;
        }
    }

    static final class UserAccount {
        private static final SecureRandom RANDOM = new SecureRandom();
        private final UserIdentifier id = new UserIdentifier();
        private final Optional<PhoneNumber> phone;
        private final Optional<PostalAddress> address;
        private EmailAddress email;
        private EmailVerification verification;
        private AccountStatus status = AccountStatus.ACTIVE;

        private UserAccount(
                EmailAddress email,
                Optional<PhoneNumber> phone,
                Optional<PostalAddress> address,
                Instant registeredAt) {
            this.email = Objects.requireNonNull(email);
            this.phone = Objects.requireNonNull(phone);
            this.address = Objects.requireNonNull(address);
            this.verification = newPendingVerification(registeredAt, Duration.ofHours(24)).pending;
        }

        UserIdentifier id() {
            return id;
        }

        synchronized EmailAddress email() {
            return email;
        }

        synchronized AccountStatus status() {
            return status;
        }

        Optional<PhoneNumber> phone() {
            return phone;
        }

        Optional<PostalAddress> address() {
            return address;
        }

        synchronized Optional<Instant> verifiedAt() {
            if (verification instanceof Verified) {
                return Optional.of(((Verified) verification).verifiedAt);
            }
            return Optional.empty();
        }

        synchronized void verifyEmail(String suppliedToken, Instant now) {
            Objects.requireNonNull(now);
            if (!(verification instanceof PendingVerification)) {
                throw new IllegalStateException("Email is already verified.");
            }
            PendingVerification pending = (PendingVerification) verification;
            if (!now.isBefore(pending.expiresAt)) {
                throw new IllegalStateException("Verification token has expired.");
            }
            if (suppliedToken == null || !MessageDigest.isEqual(
                    pending.token.getBytes(StandardCharsets.UTF_8),
                    suppliedToken.getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("Invalid verification token.");
            }
            verification = new Verified(now);
        }

        synchronized String resendVerification(Instant now, Duration lifetime) {
            if (verification instanceof Verified) {
                throw new IllegalStateException("A verified email does not need another token.");
            }
            VerificationIssue renewed = newPendingVerification(now, lifetime);
            verification = renewed.pending;
            return renewed.rawToken;
        }

        synchronized void ensureCanLogIn() {
            if (status != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Suspended or deleted accounts cannot log in.");
            }
            if (!verification.isVerified()) {
                throw new IllegalStateException("Email address must be verified before login.");
            }
        }

        synchronized void suspend() {
            requireNotDeleted();
            status = AccountStatus.SUSPENDED;
        }

        synchronized void activate() {
            requireNotDeleted();
            status = AccountStatus.ACTIVE;
        }

        synchronized void delete() {
            status = AccountStatus.DELETED;
        }

        private synchronized String replaceEmail(EmailAddress newEmail, Instant now, Duration lifetime) {
            requireNotDeleted();
            this.email = Objects.requireNonNull(newEmail);
            VerificationIssue pending = newPendingVerification(now, lifetime);
            this.verification = pending.pending;
            return pending.rawToken;
        }

        private void requireNotDeleted() {
            if (status == AccountStatus.DELETED) {
                throw new IllegalStateException("A deleted account cannot be changed.");
            }
        }

        private static VerificationIssue newPendingVerification(Instant now, Duration lifetime) {
            Objects.requireNonNull(now);
            Objects.requireNonNull(lifetime);
            if (lifetime.isZero() || lifetime.isNegative()) {
                throw new IllegalArgumentException("Token lifetime must be positive.");
            }
            byte[] tokenBytes = new byte[32];
            RANDOM.nextBytes(tokenBytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
            return new VerificationIssue(new PendingVerification(token, now.plus(lifetime)), token);
        }
    }

    static final class UserAccountRegistry {
        private final Map<EmailAddress, UserAccount> accountsByEmail = new HashMap<>();
        private final Map<UserIdentifier, UserAccount> accountsById = new HashMap<>();

        synchronized Registration register(
                EmailAddress email,
                Optional<PhoneNumber> phone,
                Optional<PostalAddress> address,
                Instant now) {
            Objects.requireNonNull(email);
            if (accountsByEmail.containsKey(email)) {
                throw new IllegalArgumentException("An account already uses this email address.");
            }
            Registration registration = createRegistration(email, phone, address, now);
            accountsByEmail.put(email, registration.account());
            accountsById.put(registration.account().id, registration.account());
            return registration;
        }

        synchronized String changeEmail(
                UserIdentifier userId,
                EmailAddress newEmail,
                Instant now,
                Duration tokenLifetime) {
            UserAccount account = accountsById.get(Objects.requireNonNull(userId));
            if (account == null) {
                throw new IllegalArgumentException("User account was not found.");
            }
            UserAccount existing = accountsByEmail.get(Objects.requireNonNull(newEmail));
            if (existing != null && existing != account) {
                throw new IllegalArgumentException("An account already uses this email address.");
            }
            EmailAddress oldEmail = account.email();
            String token = account.replaceEmail(newEmail, now, tokenLifetime);
            accountsByEmail.remove(oldEmail);
            accountsByEmail.put(newEmail, account);
            return token;
        }

        private Registration createRegistration(
                EmailAddress email,
                Optional<PhoneNumber> phone,
                Optional<PostalAddress> address,
                Instant now) {
            Objects.requireNonNull(phone);
            Objects.requireNonNull(address);
            UserAccount account = new UserAccount(email, phone, address, now);
            String token = ((PendingVerification) account.verification).token;
            return new Registration(account, token);
        }
    }
}
