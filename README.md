# Wallet API

A Java 21 API for creating accounts, depositing and withdrawing integer paise, transferring funds, and checking balances. It uses the JDK HTTP server and Jackson for JSON.

## Run locally

From the project folder, with JDK 21 and Maven installed:

```sh
mvn compile exec:java
```

Open `http://127.0.0.1:3000/`. Enter an amount in either account card and click **Send**, **Deposit**, or **Withdraw**. Stop the server with Ctrl+C.

Each card highlights the balance in rupees and shows the paise equivalent underneath. **Rupees** is selected by default and accepts up to two decimal places. Choose **Paise** to enter whole paise. Entering `10.50` rupees sends `1050` paise to the API.

If port 3000 is already in use, run `mvn compile exec:java "-Dexec.args=3001"` and open `http://127.0.0.1:3001`.

New demo accounts start at zero. Deposit adds simulated funds from outside the two-account wallet. Withdraw removes simulated funds. Send moves funds to the other account.

Balances are saved in `data/balances.json`. Use the same project directory and browser URL after a restart to see the same accounts. The browser remembers their IDs at that URL. The server allows one running instance per data file. You can pass a second argument for a separate data file, for example `mvn compile exec:java "-Dexec.args=3001 target/demo-balances.json"`.

To check the UI from zero, deposit ₹5.00 into A, send ₹1.75 to B, then withdraw ₹0.75 from B. A should show ₹3.25 and B should show ₹1.00. Withdrawing ₹1.01 from B should fail. Restart the server and refresh to verify both balances.

## Test it

Run `mvn test` from the project folder. The HTTP tests cover successful and refused transfers, withdrawals, and reopening saved balances after restarting the server.

| Method and path | JSON body | Success |
| --- | --- | --- |
| `POST /accounts` | None | `201` with `id` and `balancePaise` |
| `POST /accounts/{id}/deposits` | `{"amountPaise":500}` | `200` with `id` and `balancePaise` |
| `POST /accounts/{id}/withdrawals` | `{"amountPaise":75}` | `200` with `id` and `balancePaise` |
| `POST /transfers` | `{"fromAccountId":"sender-id","toAccountId":"recipient-id","amountPaise":175}` | `200` with `fromBalancePaise` and `toBalancePaise` |
| `GET /accounts/{id}` | None | `200` with `id` and `balancePaise` |

Invalid amounts or account IDs in the request return `400`. Unknown accounts return `404`. Insufficient funds or a balance above the supported maximum return `409`.

## How it works

`WalletController` parses requests and maps errors to HTTP responses. `WalletService` uses one lock for reads and writes. A transfer checks both accounts and the proposed balances before committing. The server saves each change by atomically replacing one snapshot that contains all balances. If saving fails, the API returns `503` and keeps the previous balances in memory. A database would be the next step for running multiple instances against the same data.
