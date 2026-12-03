package com.example.wallet;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.JacksonException;

public class WalletService {
    // Keep every amount exact when it is read as a JavaScript number.
    private static final long MAX_BALANCE = 9_007_199_254_740_991L;
    private final WalletStore store;
    private Map<String, Long> balances;

    public WalletService() {
        store = null;
        balances = new HashMap<>();
    }

    WalletService(Path file) throws IOException {
        store = new WalletStore(file);
        balances = store.load();
    }

    public synchronized Account create() {
        String id = UUID.randomUUID().toString();
        commit(Map.of(id, 0L));
        return new Account(id, 0);
    }

    public synchronized Account balance(String id) {
        return new Account(id, balanceOf(id));
    }

    public synchronized Account deposit(String id, long amount) {
        validateAmount(amount);
        long updated = credit(balanceOf(id), amount);
        commit(Map.of(id, updated));
        return new Account(id, updated);
    }

    public synchronized Account withdraw(String id, long amount) {
        validateAmount(amount);
        long updated = debit(balanceOf(id), amount);
        commit(Map.of(id, updated));
        return new Account(id, updated);
    }

    public synchronized TransferResult transfer(String fromId, String toId, long amount) {
        validateAmount(amount);
        if (fromId.equals(toId)) {
            throw new WalletException(400, "Use two distinct account IDs");
        }
        long fromBalance = balanceOf(fromId);
        long toBalance = balanceOf(toId);
        long updatedFrom = debit(fromBalance, amount);
        long updatedTo = credit(toBalance, amount);

        commit(Map.of(fromId, updatedFrom, toId, updatedTo));
        return new TransferResult(updatedFrom, updatedTo);
    }

    private void commit(Map<String, Long> changes) {
        if (store == null) {
            balances.putAll(changes);
            return;
        }
        // Publish the next state only after the complete snapshot is saved.
        Map<String, Long> next = new HashMap<>(balances);
        next.putAll(changes);
        try {
            store.save(next);
        } catch (IOException | JacksonException error) {
            System.err.println("Could not save wallet balances: " + error.getMessage());
            throw new WalletException(503, "Could not save balances. Please try again.");
        }
        balances = next;
    }

    private long balanceOf(String id) {
        Long balance = balances.get(id);
        if (balance == null) {
            throw new WalletException(404, "Account not found");
        }
        return balance;
    }

    private static void validateAmount(long amount) {
        if (amount <= 0 || amount > MAX_BALANCE) {
            throw new WalletException(400, "amountPaise must be a positive safe integer");
        }
    }

    private static long credit(long balance, long amount) {
        if (amount > MAX_BALANCE - balance) {
            throw new WalletException(409, "Balance would exceed the supported maximum");
        }
        return balance + amount;
    }

    private static long debit(long balance, long amount) {
        if (balance < amount) {
            throw new WalletException(409, "Insufficient funds");
        }
        return balance - amount;
    }

    public record Account(String id, long balancePaise) {}
    public record TransferResult(long fromBalancePaise, long toBalancePaise) {}
}
