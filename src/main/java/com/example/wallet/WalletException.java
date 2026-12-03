package com.example.wallet;

final class WalletException extends RuntimeException {
    final int status;

    WalletException(int status, String message) {
        super(message);
        this.status = status;
    }
}
