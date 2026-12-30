import { check } from 'k6';
import { login, options as buildOptions } from './lib.js';

export const options = buildOptions();

const ACCOUNTS = [
    { username: 'manuel@gmail.com', password: 'Manuelino123!' },
    { username: 'maria@gmail.com', password: 'Mariaroberta!123' },
];

export default function () {
    const account = ACCOUNTS[Math.floor(Math.random() * ACCOUNTS.length)];
    const response = login(account.username, account.password, { phase: 'load', name: 'POST /api/public/login' });
    check(response, { 'login accepted': (r) => r.status === 200 });
}
