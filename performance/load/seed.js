import http from 'k6/http';
import { check, fail } from 'k6';
import { BOOKS_URL, USERS_URL, SEED, SEED_PASSWORD, bearer, isbn, title, readerName } from './lib.js';

export const options = {
    scenarios: { seed: { executor: 'shared-iterations', vus: 1, iterations: 1, maxDuration: '30m' } },
};

export default function () {
    if (SEED_PASSWORD.length >= 12) {
        seedOnce();
    }
    else {
        fail('SEED_PASSWORD must be set and have at least 12 characters');
    }
}

function seedOnce() {
    const librarian = bearer('maria@gmail.com', 'Mariaroberta!123');
    const marker = http.get(`${BOOKS_URL}/api/books/${isbn(SEED.books)}`, { headers: { Authorization: librarian } });
    if (marker.status === 200) {
        console.log('Seed marker found: the data set is already present');
    }
    else {
        seedReaders();
        seedBooks(librarian, seedAuthors(librarian));
        console.log('Seed complete');
    }
}

function seedReaders() {
    for (let i = 1; i <= SEED.readers; i++) {
        const response = http.post(
            `${USERS_URL}/api/public/register`,
            JSON.stringify({
                username: readerName(i),
                password: SEED_PASSWORD,
                name: `Seed Reader ${i}`,
                role: 'READER',
            }),
            { headers: { 'Content-Type': 'application/json' } },
        );
        check(response, { 'reader created': (r) => r.status === 200 || r.status === 201 || r.status === 409 });
    }
}

function seedAuthors(librarian) {
    const numbers = [];
    for (let i = 1; i <= SEED.authors; i++) {
        const response = http.post(
            `${BOOKS_URL}/api/authors`,
            { name: `Seed Author ${i}`, bio: `Biography of seed author ${i}.` },
            { headers: { Authorization: librarian } },
        );
        if (check(response, { 'author created': (r) => r.status === 201 })) {
            numbers.push(response.json('authorNumber'));
        }
        else {
            fail(`Author ${i} not created: status ${response.status}`);
        }
    }
    return numbers;
}

function seedBooks(librarian, authorNumbers) {
    for (let i = 1; i <= SEED.books; i++) {
        const response = http.put(
            `${BOOKS_URL}/api/books/${isbn(i)}`,
            {
                title: title(i),
                description: `Description of seed book ${i}.`,
                genre: SEED.genres[i % SEED.genres.length],
                authors: String(authorNumbers[i % authorNumbers.length]),
            },
            { headers: { Authorization: librarian } },
        );
        check(response, { 'book created': (r) => r.status === 201 });
    }
}
