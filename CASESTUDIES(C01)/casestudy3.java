import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class casestudy3 {
    public static void main(String[] args) {
        BankAccount accountA = new BankAccount(
                new AccountNumber("ACC-100001"), Money.of("10000.00"), Money.of("2000.00"));
        BankAccount accountB = new BankAccount(
                new AccountNumber("ACC-100002"), Money.of("500.00"), Money.zero());

        accountA.deposit(Money.of("500.00"));
        TransferService.transfer(accountA, accountB, Money.of("5000.00"));

        System.out.println("Account A balance: " + accountA.balance());
        System.out.println("Account B balance: " + accountB.balance());
        System.out.println("Account A ledger entries: " + accountA.ledger().size());
        System.out.println("Account B ledger entries: " + accountB.ledger().size());
    }

    static final class Money implements Comparable<Money> {
        private final BigDecimal amount;

        private Money(BigDecimal amount) {
            this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        }

        static Money of(String amount) {
            return new Money(new BigDecimal(amount));
        }

        static Money zero() {
            return of("0.00");
        }

        Money plus(Money other) {
            return new Money(amount.add(other.amount));
        }

        Money minus(Money other) {
            return new Money(amount.subtract(other.amount));
        }

        boolean isPositive() {
            return amount.signum() > 0;
        }

        @Override
        public int compareTo(Money other) {
            return amount.compareTo(other.amount);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Money && amount.compareTo(((Money) other).amount) == 0;
        }

        @Override
        public int hashCode() {
            return amount.stripTrailingZeros().hashCode();
        }

        @Override
        public String toString() {
            return "₹" + amount.toPlainString();
        }
    }

    static final class AccountNumber {
        private final String value;

        AccountNumber(String value) {
            if (value == null || !value.matches("ACC-[A-Z0-9]{6,20}")) {
                throw new IllegalArgumentException("Account number must match ACC- followed by 6-20 letters or digits.");
            }
            this.value = value;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof AccountNumber && value.equals(((AccountNumber) other).value);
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

    enum AccountState {
        ACTIVE, FROZEN, CLOSED
    }

    enum EntryType {
        OPENING_BALANCE, DEPOSIT, WITHDRAWAL, TRANSFER_DEBIT, TRANSFER_CREDIT
    }

    static final class LedgerEntry {
        private final UUID transactionId;
        private final EntryType type;
        private final Money amount;
        private final Instant timestamp;
        private final String description;

        private LedgerEntry(UUID transactionId, EntryType type, Money amount, String description) {
            this.transactionId = Objects.requireNonNull(transactionId);
            this.type = Objects.requireNonNull(type);
            this.amount = Objects.requireNonNull(amount);
            this.timestamp = Instant.now();
            this.description = Objects.requireNonNull(description);
        }

        @Override
        public String toString() {
            return timestamp + " " + type + " " + amount + " (" + description + ")";
        }
    }

    static final class BankAccount {
        private final AccountNumber number;
        private final Money overdraftLimit;
        private final List<LedgerEntry> ledger = new ArrayList<>();
        private Money balance;
        private AccountState state = AccountState.ACTIVE;

        BankAccount(AccountNumber number, Money openingBalance, Money overdraftLimit) {
            this.number = Objects.requireNonNull(number);
            this.balance = Objects.requireNonNull(openingBalance);
            this.overdraftLimit = Objects.requireNonNull(overdraftLimit);
            if (openingBalance.compareTo(Money.zero()) < 0
                    || overdraftLimit.compareTo(Money.zero()) < 0) {
                throw new IllegalArgumentException("Opening balance and overdraft limit cannot be negative.");
            }
            ledger.add(new LedgerEntry(UUID.randomUUID(), EntryType.OPENING_BALANCE,
                    openingBalance, "Account opened"));
        }

        synchronized Money balance() {
            return balance;
        }

        synchronized AccountState state() {
            return state;
        }

        synchronized List<LedgerEntry> ledger() {
            return Collections.unmodifiableList(new ArrayList<>(ledger));
        }

        synchronized void deposit(Money amount) {
            requirePositive(amount);
            requireNotClosed();
            balance = balance.plus(amount);
            ledger.add(new LedgerEntry(UUID.randomUUID(), EntryType.DEPOSIT, amount, "Cash deposit"));
        }

        synchronized void withdraw(Money amount) {
            requirePositive(amount);
            requireActive();
            ensureWithinOverdraft(amount);
            balance = balance.minus(amount);
            ledger.add(new LedgerEntry(UUID.randomUUID(), EntryType.WITHDRAWAL, amount, "Cash withdrawal"));
        }

        synchronized void freeze() {
            if (state != AccountState.ACTIVE) {
                throw new IllegalStateException("Only an active account can be frozen.");
            }
            state = AccountState.FROZEN;
        }

        synchronized void unfreeze() {
            if (state != AccountState.FROZEN) {
                throw new IllegalStateException("Only a frozen account can be unfrozen.");
            }
            state = AccountState.ACTIVE;
        }

        synchronized void close() {
            requireActive();
            if (!balance.equals(Money.zero())) {
                throw new IllegalStateException("An account must have a zero balance before it can be closed.");
            }
            state = AccountState.CLOSED;
        }

        private void requireActive() {
            if (state != AccountState.ACTIVE) {
                throw new IllegalStateException("Account must be active to perform this operation.");
            }
        }

        private void requireNotClosed() {
            if (state == AccountState.CLOSED) {
                throw new IllegalStateException("A closed account cannot receive deposits.");
            }
        }

        private void ensureWithinOverdraft(Money amount) {
            if (balance.minus(amount).compareTo(Money.zero().minus(overdraftLimit)) < 0) {
                throw new IllegalStateException("Withdrawal exceeds the overdraft limit.");
            }
        }

        private static void requirePositive(Money amount) {
            if (amount == null || !amount.isPositive()) {
                throw new IllegalArgumentException("Transaction amount must be greater than zero.");
            }
        }
    }

    static final class TransferService {
        private TransferService() {
        }

        static synchronized void transfer(BankAccount source, BankAccount destination, Money amount) {
            Objects.requireNonNull(source);
            Objects.requireNonNull(destination);
            BankAccount.requirePositive(amount);
            if (source == destination || source.number.equals(destination.number)) {
                throw new IllegalArgumentException("Source and destination accounts must be different.");
            }

            BankAccount first = source.number.toString().compareTo(destination.number.toString()) < 0
                    ? source : destination;
            BankAccount second = first == source ? destination : source;

            synchronized (first) {
                synchronized (second) {
                    source.requireActive();
                    destination.requireActive();
                    source.ensureWithinOverdraft(amount);

                    UUID transactionId = UUID.randomUUID();
                    Money sourceBalance = source.balance.minus(amount);
                    Money destinationBalance = destination.balance.plus(amount);
                    LedgerEntry debit = new LedgerEntry(transactionId, EntryType.TRANSFER_DEBIT,
                            amount, "Transfer to " + destination.number);
                    LedgerEntry credit = new LedgerEntry(transactionId, EntryType.TRANSFER_CREDIT,
                            amount, "Transfer from " + source.number);

                    source.balance = sourceBalance;
                    destination.balance = destinationBalance;
                    source.ledger.add(debit);
                    destination.ledger.add(credit);
                }
            }
        }
    }
}
