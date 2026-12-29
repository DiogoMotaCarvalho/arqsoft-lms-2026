import http from 'k6/http';
import { check } from 'k6';
import { BOOKS_URL, SEED, bearer, isbn, title, options as buildOptions } from './lib.js';

export const options = buildOptions();

export function setup() {
    return { token: bearer('manuel@gmail.com', 'Manuelino123!') };
}

export default function (data) {
    const index = 1 + Math.floor(Math.random() * SEED.books);
    const params = { headers: { Authorization: data.token }, tags: { phase: 'load' } };
    if (Math.random() < 0.8) {
        const response = http.get(`${BOOKS_URL}/api/books/${isbn(index)}`, Object.assign({}, params, { tags: { phase: 'load', name: 'GET /api/books/{isbn}' } }));
        check(response, { 'book found': (r) => r.status === 200 });
    }
    else {
        const response = http.get(`${BOOKS_URL}/api/books?title=${encodeURIComponent(title(index))}`, Object.assign({}, params, { tags: { phase: 'load', name: 'GET /api/books?title=' } }));
        check(response, { 'books listed': (r) => r.status === 200 });
    }
}
