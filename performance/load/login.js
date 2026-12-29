import { check } from 'k6';
import { SEED, SEED_PASSWORD, login, readerName, options as buildOptions } from './lib.js';

export const options = buildOptions();

export default function () {
    const index = 1 + Math.floor(Math.random() * SEED.readers);
    const response = login(readerName(index), SEED_PASSWORD, { phase: 'load', name: 'POST /api/public/login' });
    check(response, { 'login accepted': (r) => r.status === 200 });
}
