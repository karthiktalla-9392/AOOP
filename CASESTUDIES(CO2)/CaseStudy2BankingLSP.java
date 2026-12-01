import java.util.*;

/**
 * Case Study 2: Online Banking System - Liskov Substitution Principle
 * Aligned with Case_Study_2.pdf.
 *
 * Compile: javac CaseStudy2BankingLSP.java
 * Run:     java CaseStudy2BankingLSP
 */
public class CaseStudy2BankingLSP {
    interface Depositable {
        void deposit(double amount);
        double getBalance();
    }

    interface Withdrawable extends Depositable {
        boolean withdraw(double amount);
    }

    abstract static class AbstractAccount implements Depositable {
        private final String accountNumber;
        protected double balance;

        AbstractAccount(String accountNumber, double openingBalance) {
            if (accountNumber == null || accountNumber.isBlank()
                    || !Double.isFinite(openingBalance) || openingBalance < 0)
                throw new IllegalArgumentException("Invalid account details");
            this.accountNumber = accountNumber;
            this.balance = openingBalance;
        }

        String getAccountNumber() { return accountNumber; }
        public double getBalance() { return balance; }

        public void deposit(double amount) {
            if (!Double.isFinite(amount) || amount <= 0)
                throw new IllegalArgumentException("Deposit must be positive and finite");
            balance += amount;
        }
    }

    static final class SavingsAccount extends AbstractAccount implements Withdrawable {
        SavingsAccount(String number, double openingBalance) {
            super(number, openingBalance);
        }
        public boolean withdraw(double amount) {
            validateWithdrawal(amount);
            if (amount > balance) return false;
            balance -= amount;
            return true;
        }
    }

    static final class CurrentAccount extends AbstractAccount implements Withdrawable {
        private final double overdraftLimit;
        CurrentAccount(String number, double openingBalance, double overdraftLimit) {
            super(number, openingBalance);
            if (!Double.isFinite(overdraftLimit) || overdraftLimit < 0)
                throw new IllegalArgumentException("Invalid overdraft limit");
            this.overdraftLimit = overdraftLimit;
        }
        public boolean withdraw(double amount) {
            validateWithdrawal(amount);
            if (balance - amount < -overdraftLimit) return false;
            balance -= amount;
            return true;
        }
    }

    /** Fixed deposits intentionally do not implement Withdrawable before maturity. */
    static final class FixedDepositAccount extends AbstractAccount {
        private final double maturityAmount;
        private final int maturityYear;
        private boolean matured;

        FixedDepositAccount(String number, double principal, double maturityAmount, int maturityYear) {
            super(number, principal);
            if (!Double.isFinite(maturityAmount) || maturityAmount < principal)
                throw new IllegalArgumentException("Invalid maturity amount");
            this.maturityAmount = maturityAmount;
            this.maturityYear = maturityYear;
        }

        double mature(int currentYear) {
            if (currentYear < maturityYear) throw new IllegalStateException("Fixed deposit has not matured");
            if (!matured) {
                balance = maturityAmount;
                matured = true;
            }
            return balance;
        }
    }

    private static void validateWithdrawal(double amount) {
        if (!Double.isFinite(amount) || amount <= 0)
            throw new IllegalArgumentException("Withdrawal amount must be positive and finite");
    }

    // Client code depends on an abstraction and never checks the concrete account type.
    static void depositForAnyAccount(Depositable account, double amount) {
        double before = account.getBalance();
        account.deposit(amount);
        if (Math.abs(account.getBalance() - (before + amount)) > 0.0001)
            throw new AssertionError("Deposit postcondition failed");
    }

    static boolean withdrawFromEligibleAccount(Withdrawable account, double amount) {
        double before = account.getBalance();
        boolean result = account.withdraw(amount);
        if (result && Math.abs(account.getBalance() - (before - amount)) > 0.0001)
            throw new AssertionError("Withdrawal postcondition failed");
        if (!result && Math.abs(account.getBalance() - before) > 0.0001)
            throw new AssertionError("Failed withdrawal must not change balance");
        return result;
    }

    static void testDepositable(Depositable account) {
        double before = account.getBalance();
        account.deposit(100);
        if (Math.abs(account.getBalance() - before - 100) > 0.0001)
            throw new AssertionError("Deposit substitution test failed");
        for (double invalid : new double[]{0, -10}) {
            try {
                account.deposit(invalid);
                throw new AssertionError("Invalid deposit accepted");
            } catch (IllegalArgumentException expected) { }
        }
    }

    static void testWithdrawable(Withdrawable account) {
        double before = account.getBalance();
        if (!account.withdraw(10)) throw new AssertionError("Valid withdrawal should succeed");
        if (Math.abs(account.getBalance() - before + 10) > 0.0001)
            throw new AssertionError("Balance did not decrease by requested amount");
        double after = account.getBalance();
        if (account.withdraw(1_000_000)) throw new AssertionError("Excess withdrawal should fail");
        if (Math.abs(account.getBalance() - after) > 0.0001)
            throw new AssertionError("Failed withdrawal changed balance");
    }

    public static void main(String[] args) {
        SavingsAccount savings = new SavingsAccount("S-100", 1500);
        CurrentAccount current = new CurrentAccount("C-200", 1000, 500);
        FixedDepositAccount fixed = new FixedDepositAccount("F-300", 5000, 5600, 2027);

        List<Depositable> depositableAccounts = List.of(savings, current, fixed);
        for (Depositable account : depositableAccounts) testDepositable(account);
        System.out.println("Depositable contract tests passed for Savings, Current and Fixed Deposit.");

        testWithdrawable(savings);
        testWithdrawable(current);
        System.out.println("Withdrawable contract tests passed for Savings and Current.");

        System.out.println("Current account overdraft example: "
                + withdrawFromEligibleAccount(current, 1200));
        try {
            fixed.mature(2026);
        } catch (IllegalStateException e) {
            System.out.println("Fixed deposit restriction: " + e.getMessage());
        }
        System.out.println("Fixed deposit maturity value in 2027: " + fixed.mature(2027));

        System.out.println("LSP design: clients use Depositable or Withdrawable capabilities,");
        System.out.println("so FixedDepositAccount is not forced to promise unsupported withdrawal.");
    }
}
