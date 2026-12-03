const forms = [...document.querySelectorAll('form[data-wallet]')];
const status = document.querySelector('#status');
const number = new Intl.NumberFormat('en-IN');
const storageKey = 'wallet-demo-accounts';
let accounts;

async function request(path, method = 'GET', body) {
  const options = { method };
  if (body !== undefined) {
    options.headers = { 'Content-Type': 'application/json' };
    options.body = JSON.stringify(body);
  }
  const response = await fetch(path, options);
  const result = await response.json();
  if (!response.ok) {
    const error = new Error(result.error || 'Request failed');
    error.status = response.status;
    throw error;
  }
  return result;
}

function showStatus(message, isError = false) {
  status.textContent = message;
  status.dataset.error = String(isError);
}

function setBusy(busy) {
  for (const form of forms) {
    form.elements.amount.disabled = busy;
    for (const button of form.querySelectorAll('button')) {
      button.disabled = busy;
    }
  }
}

function showBalances() {
  for (const key of ['a', 'b']) {
    document.querySelector('#balance-' + key).textContent = number.format(accounts[key].balancePaise);
  }
}

async function loadAccounts() {
  const saved = localStorage.getItem(storageKey);
  if (saved) {
    const { a, b } = JSON.parse(saved);
    try {
      const [left, right] = await Promise.all([request('/accounts/' + a), request('/accounts/' + b)]);
      return { a: left, b: right };
    } catch (error) {
      if (error.status !== 404) throw error;
    }
  }
  const [a, b] = await Promise.all([request('/accounts', 'POST'), request('/accounts', 'POST')]);
  localStorage.setItem(storageKey, JSON.stringify({ a: a.id, b: b.id }));
  return { a, b };
}

for (const form of forms) {
  form.addEventListener('submit', async event => {
    event.preventDefault();
    const input = form.elements.amount;
    const amountPaise = Number(input.value);
    if (!/^[0-9]+$/.test(input.value) || !Number.isSafeInteger(amountPaise) || amountPaise <= 0) {
      showStatus('Enter a positive whole number of paise.', true);
      return;
    }

    const from = form.dataset.wallet;
    const to = from === 'a' ? 'b' : 'a';
    const action = event.submitter?.value || 'send';
    const accountName = 'Account ' + from.toUpperCase();
    const amountLabel = number.format(amountPaise) + ' paise';
    setBusy(true);
    showStatus('Updating balances…');
    try {
      if (action === 'send') {
        const result = await request('/transfers', 'POST', {
          fromAccountId: accounts[from].id,
          toAccountId: accounts[to].id,
          amountPaise,
        });
        accounts[from].balancePaise = result.fromBalancePaise;
        accounts[to].balancePaise = result.toBalancePaise;
        showStatus('Sent ' + amountLabel + ' from ' + accountName + ' to Account ' + to.toUpperCase() + '.');
      } else {
        const deposit = action === 'deposit';
        const path = '/accounts/' + accounts[from].id + (deposit ? '/deposits' : '/withdrawals');
        accounts[from] = await request(path, 'POST', { amountPaise });
        showStatus(deposit ? 'Deposited ' + amountLabel + ' into ' + accountName + '.'
          : 'Withdrew ' + amountLabel + ' from ' + accountName + '.');
      }
      showBalances();
      input.value = '';
    } catch (error) {
      const message = error.status === 409 && error.message === 'Insufficient funds'
        ? 'Insufficient funds in ' + accountName + '.'
        : error.status ? error.message : 'Could not confirm the request. Refresh to check both balances.';
      showStatus(message, true);
    } finally {
      setBusy(false);
      input.focus();
    }
  });
}

try {
  accounts = await loadAccounts();
  showBalances();
  setBusy(false);
  showStatus('Enter an amount and choose an action.');
} catch {
  showStatus('Could not load demo accounts. Refresh the page to try again.', true);
}
