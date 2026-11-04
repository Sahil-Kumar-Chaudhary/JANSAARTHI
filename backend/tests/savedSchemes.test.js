/**
 * Milestone 4 Backend Test Suite: Saved Schemes Model & Authenticated APIs (SIH26092)
 *
 * Covers:
 * 1. Database unavailable behavior (HTTP 503 on GET / POST / DELETE when disconnected)
 * 2. Unauthenticated access rejected with HTTP 401
 * 3. Saving a valid canonical scheme (POST /api/saved-schemes -> 201)
 * 4. Duplicate save prevention for same user (409 ALREADY_SAVED + unique compound index check)
 * 5. Listing saved schemes joined dynamically with latest Scheme collection records + pagination
 * 6. Saving a nonexistent scheme (404 SCHEME_NOT_FOUND)
 * 7. Missing / malformed schemeId rejected cleanly (400 INVALID_SCHEME_ID)
 * 8. Cross-user isolation: independent saves of same schemeId, ignoring body userId/mobile,
 *    isolated deletion, and inability to delete another user's saved record
 * 9. Graceful handling when a saved scheme record is no longer present in Scheme catalogue
 * 10. Clean removal of saved scheme (DELETE /api/saved-schemes/:schemeId -> 200 & 404 after delete)
 */

const assert = require('assert');
const http = require('http');
const mongoose = require('mongoose');
const jwt = require('jsonwebtoken');
const path = require('path');
require('dotenv').config({ path: path.resolve(__dirname, '../.env') });

const app = require('../src/app');
const User = require('../src/models/User');
const Scheme = require('../src/models/Scheme');
const SavedScheme = require('../src/models/SavedScheme');

const JWT_SECRET = process.env.JWT_SECRET || 'jansaarthi_secret';

let server;
let baseUrl;

function makeRequest(method, endpoint, body = null, headers = {}) {
    return new Promise((resolve, reject) => {
        const url = new URL(endpoint, baseUrl);
        const reqHeaders = { ...headers };
        let payload = null;

        if (body !== null && body !== undefined) {
            payload = typeof body === 'string' ? body : JSON.stringify(body);
            reqHeaders['Content-Type'] = 'application/json';
            reqHeaders['Content-Length'] = Buffer.byteLength(payload);
        }

        const options = {
            hostname: url.hostname,
            port: url.port,
            path: url.pathname + url.search,
            method,
            headers: reqHeaders,
            timeout: 15000
        };

        const req = http.request(options, (res) => {
            let raw = '';
            res.on('data', chunk => { raw += chunk; });
            res.on('end', () => {
                let parsed = null;
                try { parsed = JSON.parse(raw); } catch (_e) { parsed = raw; }
                resolve({ status: res.statusCode, body: parsed });
            });
        });

        req.on('error', reject);
        req.on('timeout', () => req.destroy(new Error(`Timeout on ${method} ${endpoint}`)));
        if (payload) req.write(payload);
        req.end();
    });
}

async function runTests() {
    console.log('\n=== JANSAARTHI Saved Schemes Test Suite (Milestone 4) ===\n');
    let passed = 0;
    let failed = 0;

    async function test(name, fn) {
        process.stdout.write(`• ${name}... `);
        try {
            await fn();
            console.log('PASSED');
            passed++;
        } catch (err) {
            console.log(`FAILED\n  Error: ${err.message}`);
            failed++;
        }
    }

    if (mongoose.connection.readyState !== 0) {
        await mongoose.disconnect();
    }

    await new Promise((resolve) => {
        server = app.listen(0, '127.0.0.1', () => {
            baseUrl = `http://127.0.0.1:${server.address().port}`;
            resolve();
        });
    });

    const createdUserIds = [];
    const createdTempSchemeIds = [];

    try {
        // 1. Disconnected DB -> 503 DATABASE_UNAVAILABLE
        await test('Returns HTTP 503 DATABASE_UNAVAILABLE across GET/POST/DELETE when MongoDB is disconnected', async () => {
            const gRes = await makeRequest('GET', '/api/saved-schemes');
            assert.strictEqual(gRes.status, 503);
            assert.strictEqual(gRes.body.code, 'DATABASE_UNAVAILABLE');

            const pRes = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH001' });
            assert.strictEqual(pRes.status, 503);
            assert.strictEqual(pRes.body.code, 'DATABASE_UNAVAILABLE');

            const dRes = await makeRequest('DELETE', '/api/saved-schemes/SCH001');
            assert.strictEqual(dRes.status, 503);
            assert.strictEqual(dRes.body.code, 'DATABASE_UNAVAILABLE');
        });

        // Connect cleanly to MongoDB
        await mongoose.connect(process.env.MONGODB_URI, {
            dbName: process.env.MONGODB_DB_NAME || 'jansaarthi'
        });
        await SavedScheme.init();

        // 2. Unauthenticated access -> 401
        await test('Rejects unauthenticated GET/POST/DELETE requests with HTTP 401', async () => {
            const gRes = await makeRequest('GET', '/api/saved-schemes');
            assert.strictEqual(gRes.status, 401);

            const pRes = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH001' });
            assert.strictEqual(pRes.status, 401);

            const dRes = await makeRequest('DELETE', '/api/saved-schemes/SCH001');
            assert.strictEqual(dRes.status, 401);
        });

        // Create two temporary isolated test users (cleaned in finally)
        const userA = await User.create({
            name: 'M4 Saved User A',
            mobile: '9995550001',
            email: 'm4.saved.a@jansaarthi.test',
            passwordHash: 'hashed_dummy'
        });
        createdUserIds.push(userA._id);
        const tokenA = jwt.sign({ userId: String(userA._id) }, JWT_SECRET, { expiresIn: '1h' });

        const userB = await User.create({
            name: 'M4 Saved User B',
            mobile: '9995550002',
            email: 'm4.saved.b@jansaarthi.test',
            passwordHash: 'hashed_dummy'
        });
        createdUserIds.push(userB._id);
        const tokenB = jwt.sign({ userId: String(userB._id) }, JWT_SECRET, { expiresIn: '1h' });

        // 3. Compound index verification + validation errors
        await test('Enforces unique compound index { userId: 1, schemeId: 1 } on SavedScheme model', async () => {
            const indexes = await SavedScheme.collection.indexes();
            const hasUniqueCompound = indexes.some(idx =>
                idx.unique === true &&
                idx.key &&
                idx.key.userId === 1 &&
                idx.key.schemeId === 1
            );
            assert.strictEqual(hasUniqueCompound, true, 'Expected unique compound index { userId: 1, schemeId: 1 }');
        });

        await test('Rejects missing, empty, or malformed schemeId cleanly with HTTP 400', async () => {
            const missingBody = await makeRequest('POST', '/api/saved-schemes', {}, { Authorization: `Bearer ${tokenA}` });
            assert.strictEqual(missingBody.status, 400);
            assert.strictEqual(missingBody.body.code, 'INVALID_SCHEME_ID');

            const blankId = await makeRequest('POST', '/api/saved-schemes', { schemeId: '   ' }, { Authorization: `Bearer ${tokenA}` });
            assert.strictEqual(blankId.status, 400);
            assert.strictEqual(blankId.body.code, 'INVALID_SCHEME_ID');

            const badChars = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH 001!' }, { Authorization: `Bearer ${tokenA}` });
            assert.strictEqual(badChars.status, 400);
            assert.strictEqual(badChars.body.code, 'INVALID_SCHEME_ID');

            const badDelete = await makeRequest('DELETE', '/api/saved-schemes/$$invalid$$', null, { Authorization: `Bearer ${tokenA}` });
            assert.strictEqual(badDelete.status, 400);
            assert.strictEqual(badDelete.body.code, 'INVALID_SCHEME_ID');
        });

        // 4. Nonexistent scheme
        await test('Rejects saving a nonexistent scheme with HTTP 404 SCHEME_NOT_FOUND', async () => {
            const res = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH99999' }, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(res.status, 404);
            assert.strictEqual(res.body.code, 'SCHEME_NOT_FOUND');
        });

        // 5. Save valid scheme + Duplicate prevention + Listing with live Scheme join
        await test('Saves valid canonical scheme (201) and prevents duplicate save for same user (409)', async () => {
            const createRes = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'sch001' }, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(createRes.status, 201);
            assert.strictEqual(createRes.body.status, 'success');
            assert.strictEqual(createRes.body.data.schemeId, 'SCH001');
            assert.strictEqual(createRes.body.data.isAvailable, true);
            assert.ok(createRes.body.data.savedAt);
            assert.strictEqual(createRes.body.data.scheme.schemeId, 'SCH001');
            assert.strictEqual(createRes.body.data.scheme.verificationStatus, 'Unverified');

            // Second attempt by same user must fail with 409 and NOT duplicate DB record
            const dupRes = await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH001' }, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(dupRes.status, 409);
            assert.strictEqual(dupRes.body.code, 'ALREADY_SAVED');

            const count = await SavedScheme.countDocuments({ userId: userA._id, schemeId: 'SCH001' });
            assert.strictEqual(count, 1);
        });

        await test('Lists saved schemes for authenticated user with latest live Scheme data and pagination', async () => {
            await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH002' }, {
                Authorization: `Bearer ${tokenA}`
            });

            const listRes = await makeRequest('GET', '/api/saved-schemes?page=1&limit=1', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(listRes.status, 200);
            assert.strictEqual(listRes.body.status, 'success');
            assert.strictEqual(listRes.body.total, 2);
            assert.strictEqual(listRes.body.page, 1);
            assert.strictEqual(listRes.body.limit, 1);
            assert.strictEqual(listRes.body.totalPages, 2);
            assert.strictEqual(listRes.body.data.length, 1);
            assert.ok(listRes.body.data[0].scheme);
            assert.strictEqual(listRes.body.data[0].scheme.schemeStatus, 'unknown');
        });

        // 6. Cross-user isolation
        await test('Enforces strict cross-user isolation for save, list, and delete', async () => {
            // User B can independently save SCH001
            const bSave1 = await makeRequest('POST', '/api/saved-schemes', {
                schemeId: 'SCH001',
                userId: String(userA._id), // Attempted spoofing in body must be ignored!
                mobile: '9995550001'
            }, {
                Authorization: `Bearer ${tokenB}`
            });
            assert.strictEqual(bSave1.status, 201);

            await makeRequest('POST', '/api/saved-schemes', { schemeId: 'SCH003' }, {
                Authorization: `Bearer ${tokenB}`
            });

            // User A's list does NOT see User B's SCH003
            const listA = await makeRequest('GET', '/api/saved-schemes', null, {
                Authorization: `Bearer ${tokenA}`
            });
            const idsA = listA.body.data.map(d => d.schemeId);
            assert.deepStrictEqual(idsA.sort(), ['SCH001', 'SCH002']);

            // User A cannot delete User B's SCH003
            const delOther = await makeRequest('DELETE', '/api/saved-schemes/SCH003', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(delOther.status, 404);
            assert.strictEqual(delOther.body.code, 'SAVED_SCHEME_NOT_FOUND');

            // User A deleting SCH001 leaves User B's SCH001 intact
            const delA = await makeRequest('DELETE', '/api/saved-schemes/SCH001', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(delA.status, 200);

            const bCount = await SavedScheme.countDocuments({ userId: userB._id, schemeId: 'SCH001' });
            assert.strictEqual(bCount, 1);
        });

        // 7. Scheme no longer available in catalogue handled gracefully
        await test('Handles saved record whose underlying Scheme no longer exists gracefully', async () => {
            const tempSchemeId = 'SCH998TEMP';
            await Scheme.create({
                schemeId: tempSchemeId,
                schemeName: 'Temporary Test Removal Scheme',
                category: 'Social Welfare & Empowerment'
            });
            createdTempSchemeIds.push(tempSchemeId);

            const saveTmp = await makeRequest('POST', '/api/saved-schemes', { schemeId: tempSchemeId }, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(saveTmp.status, 201);

            // Simulate scheme removal from catalogue
            await Scheme.deleteOne({ schemeId: tempSchemeId });

            const listRes = await makeRequest('GET', '/api/saved-schemes', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(listRes.status, 200);
            const missingEntry = listRes.body.data.find(d => d.schemeId === tempSchemeId);
            assert.ok(missingEntry, 'Saved reference should still be surfaced without crashing');
            assert.strictEqual(missingEntry.isAvailable, false);
            assert.strictEqual(missingEntry.scheme, null);
            assert.ok(typeof missingEntry.unavailableReason === 'string' && missingEntry.unavailableReason.length > 0);

            // User can still delete unavailable entry cleanly
            const delTmp = await makeRequest('DELETE', `/api/saved-schemes/${tempSchemeId}`, null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(delTmp.status, 200);
        });

        // 8. Delete behavior & idempotent 404 afterward
        await test('Deletes saved scheme cleanly (200) and returns 404 on subsequent delete', async () => {
            const delRes = await makeRequest('DELETE', '/api/saved-schemes/SCH002', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(delRes.status, 200);
            assert.strictEqual(delRes.body.data.schemeId, 'SCH002');

            const secondDel = await makeRequest('DELETE', '/api/saved-schemes/SCH002', null, {
                Authorization: `Bearer ${tokenA}`
            });
            assert.strictEqual(secondDel.status, 404);
            assert.strictEqual(secondDel.body.code, 'SAVED_SCHEME_NOT_FOUND');
        });

    } finally {
        if (createdUserIds.length > 0 && mongoose.connection.readyState === 1) {
            await SavedScheme.deleteMany({ userId: { $in: createdUserIds } });
            await User.deleteMany({ _id: { $in: createdUserIds } });
        }
        if (createdTempSchemeIds.length > 0 && mongoose.connection.readyState === 1) {
            await Scheme.deleteMany({ schemeId: { $in: createdTempSchemeIds } });
        }
        if (mongoose.connection.readyState === 1) {
            await mongoose.disconnect();
        }
        server.close();
    }

    console.log(`\nSaved Schemes Test Summary: ${passed} passed, ${failed} failed\n`);
    if (failed > 0) {
        process.exit(1);
    }
}

runTests();
