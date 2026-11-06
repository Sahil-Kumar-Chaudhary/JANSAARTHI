/**
 * Milestone 5 Test Suite: Guided AI Requirement Clarification Engine & Session APIs
 */

const assert = require('assert');
const http = require('http');
const mongoose = require('mongoose');
const jwt = require('jsonwebtoken');
const path = require('path');
require('dotenv').config({ path: path.resolve(__dirname, '../.env') });

const app = require('../src/app');
const User = require('../src/models/User');
const ClarificationSession = require('../src/models/ClarificationSession');
const { ELIGIBILITY_STATUS, OCCUPATION_ALIGNMENT_STATUS } = require('../src/services/recommendation/constants');
const { SPECIAL_VALUES } = require('../src/services/clarification/questionCatalog');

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
            timeout: 20000
        };

        const req = http.request(options, (res) => {
            let data = '';
            res.on('data', chunk => { data += chunk; });
            res.on('end', () => {
                let parsed = null;
                try { parsed = JSON.parse(data); } catch (_e) { parsed = data; }
                resolve({ status: res.statusCode, headers: res.headers, body: parsed });
            });
        });

        req.on('error', reject);
        req.on('timeout', () => {
            req.destroy(new Error(`Request timed out for ${method} ${endpoint}`));
        });

        if (payload) req.write(payload);
        req.end();
    });
}

async function runTests() {
    console.log('\n=== JANSAARTHI Guided Clarification Engine Test Suite (Milestone 5) ===\n');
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
    const createdSessionIds = [];

    try {
        await test('Returns HTTP 503 across clarify endpoints when MongoDB is disconnected', async () => {
            const r1 = await makeRequest('POST', '/api/recommendations/clarify/start', { requirement: 'expand shop' });
            assert.strictEqual(r1.status, 503);
            assert.strictEqual(r1.body.code, 'DATABASE_UNAVAILABLE');

            const r2 = await makeRequest('POST', '/api/recommendations/clarify/complete', { sessionId: 'cs_1234567890' });
            assert.strictEqual(r2.status, 503);
        });

        await mongoose.connect(process.env.MONGODB_URI, {
            dbName: process.env.MONGODB_DB_NAME || 'jansaarthi'
        });

        await test('Rejects unauthenticated requests across clarify start/answer/complete/get (HTTP 401)', async () => {
            const sRes = await makeRequest('POST', '/api/recommendations/clarify/start', { requirement: 'expand shop' });
            const aRes = await makeRequest('POST', '/api/recommendations/clarify/answer', { sessionId: 'cs_12345678', questionId: 'occupation' });
            const cRes = await makeRequest('POST', '/api/recommendations/clarify/complete', { sessionId: 'cs_12345678' });
            const gRes = await makeRequest('GET', '/api/recommendations/clarify/cs_12345678');

            assert.strictEqual(sRes.status, 401);
            assert.strictEqual(aRes.status, 401);
            assert.strictEqual(cRes.status, 401);
            assert.strictEqual(gRes.status, 401);
        });

        const completeUser = await User.create({
            name: 'M5 Complete Shop User',
            mobile: '9997770001',
            email: 'm5.complete@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            age: 34,
            gender: 'Male',
            state: 'Gujarat',
            district: 'Surat',
            occupation: 'Permanent shopkeeper',
            businessType: 'Retail Kirana Store',
            purpose: 'Working capital for my kirana store expansion',
            annualFamilyIncome: 240000
        });
        createdUserIds.push(completeUser._id);
        const completeToken = jwt.sign({ userId: String(completeUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        const sparseUser = await User.create({
            name: 'M5 Sparse User',
            mobile: '9997770002',
            email: 'm5.sparse@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            occupation: 'Unknown'
        });
        createdUserIds.push(sparseUser._id);
        const sparseToken = jwt.sign({ userId: String(sparseUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        const selfEmployedUser = await User.create({
            name: 'M5 Self Employed User',
            mobile: '9997770003',
            email: 'm5.self@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            occupation: 'Self-employed',
            state: 'Maharashtra'
        });
        createdUserIds.push(selfEmployedUser._id);
        const selfToken = jwt.sign({ userId: String(selfEmployedUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        const farmerUser = await User.create({
            name: 'M5 Farmer Known State',
            mobile: '9997770004',
            email: 'm5.farmer@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            occupation: 'Farmer',
            state: 'Maharashtra'
        });
        createdUserIds.push(farmerUser._id);
        const farmerToken = jwt.sign({ userId: String(farmerUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        await test('Complete profile with specific goal requires no unnecessary questions', async () => {
            const res = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Working capital for my kirana store'
            }, { Authorization: `Bearer ${completeToken}` });

            assert.strictEqual(res.status, 200);
            createdSessionIds.push(res.body.sessionId);
            assert.strictEqual(res.body.clarificationNeeded, false);
            assert.strictEqual(res.body.readyForRecommendations, true);
            assert.strictEqual(res.body.currentQuestion, null);
        });

        await test('Already-known profile information (Farmer + Maharashtra) is not asked again', async () => {
            const res = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Need crop insurance and irrigation assistance'
            }, { Authorization: `Bearer ${farmerToken}` });

            assert.strictEqual(res.status, 200);
            createdSessionIds.push(res.body.sessionId);
            if (res.body.currentQuestion) {
                assert.notStrictEqual(res.body.currentQuestion.questionId, 'occupation');
                assert.notStrictEqual(res.body.currentQuestion.questionId, 'state');
            }
        });

        await test('Missing occupation on shop expansion query asks occupation first and does NOT treat shopkeeper as street vendor', async () => {
            const startRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'I need financial assistance to expand my shop'
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(startRes.status, 200);
            const sessionId = startRes.body.sessionId;
            createdSessionIds.push(sessionId);
            assert.strictEqual(startRes.body.clarificationNeeded, true);
            assert.strictEqual(startRes.body.currentQuestion.questionId, 'occupation');

            // Select Permanent shopkeeper -> should ask businessType next (not assume street vendor)
            const a1 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: 'Permanent shopkeeper'
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(a1.status, 200);
            assert.strictEqual(a1.body.currentQuestion.questionId, 'businessType');

            // Select Kirana store -> asks purpose/state
            const a2 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'businessType',
                selectedValue: 'Kirana store'
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(a2.status, 200);

            const completeRes = await makeRequest('POST', '/api/recommendations/clarify/complete', {
                sessionId,
                useRag: false
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(completeRes.status, 200);
            assert.strictEqual(completeRes.body.status, 'success');
            assert.ok(completeRes.body.recommendations.length > 0);
            const svanidhi = completeRes.body.recommendations.find(r => r.schemeId === 'SCH005');
            if (svanidhi) {
                assert.notStrictEqual(svanidhi.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.MATCHED);
                assert.strictEqual(svanidhi.occupationAssessment.clarificationRequired, true);
            }
            for (const item of completeRes.body.recommendations) {
                assert.strictEqual(item.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
                assert.strictEqual(item.matchPercentage, undefined);
            }
        });

        await test('Explicit street-vendor answer is recognized as Matched on PM SVANidhi', async () => {
            const startRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Need working capital loan for business'
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(startRes.status, 200);
            const sessionId = startRes.body.sessionId;
            createdSessionIds.push(sessionId);
            assert.strictEqual(startRes.body.currentQuestion.questionId, 'occupation');

            const a1 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: 'Street vendor'
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(a1.status, 200);
            // Must not redundantly ask businessType after explicit Street vendor confirmation
            if (a1.body.currentQuestion) {
                assert.notStrictEqual(a1.body.currentQuestion.questionId, 'businessType');
            }

            const comp = await makeRequest('POST', '/api/recommendations/clarify/complete', {
                sessionId,
                useRag: false
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(comp.status, 200);
            const svanidhi = comp.body.recommendations.find(r => r.schemeId === 'SCH005');
            assert.ok(svanidhi, 'Expected SCH005 PM SVANidhi in results for confirmed street vendor');
            assert.strictEqual(svanidhi.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.MATCHED);
        });

        await test('Vague requirement without clear domain intent asks purpose first', async () => {
            const vagueRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'I need financial help'
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(vagueRes.status, 200);
            createdSessionIds.push(vagueRes.body.sessionId);
            assert.strictEqual(vagueRes.body.clarificationNeeded, true);
            assert.strictEqual(vagueRes.body.currentQuestion.questionId, 'purpose');
        });

        await test('Ambiguous Self-employed occupation prompts occupation clarification when intent is known', async () => {
            const startRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'I need financial assistance to grow my business'
            }, { Authorization: `Bearer ${selfToken}` });

            assert.strictEqual(startRes.status, 200);
            createdSessionIds.push(startRes.body.sessionId);
            assert.strictEqual(startRes.body.clarificationNeeded, true);
            assert.strictEqual(startRes.body.currentQuestion.questionId, 'occupation');
            assert.ok(startRes.body.currentQuestion.reason.includes('Self-employed'));
        });

        await test('Supports free-text Other option, rejects blank Other text, and edits previous answers without duplicate questions', async () => {
            const startRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Need business support'
            }, { Authorization: `Bearer ${sparseToken}` });
            const sessionId = startRes.body.sessionId;
            createdSessionIds.push(sessionId);

            // Empty freeText with __OTHER__ rejected with 400
            const badOther = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: SPECIAL_VALUES.OTHER,
                freeText: '   '
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(badOther.status, 400);

            // Valid __OTHER__ custom text accepted
            const goodOther = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: SPECIAL_VALUES.OTHER,
                freeText: 'Handloom weaver'
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(goodOther.status, 200);
            assert.strictEqual(goodOther.body.temporaryOverrides.occupation, 'Handloom weaver');

            // Back / edit Q1 from Handloom weaver -> Farmer
            const edited = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: 'Farmer'
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(edited.status, 200);
            assert.strictEqual(edited.body.answers.length, 1);
            assert.strictEqual(edited.body.temporaryOverrides.occupation, 'Farmer');
            const askedCount = edited.body.answers.filter(a => a.questionId === 'occupation').length;
            assert.strictEqual(askedCount, 1);
        });

        await test('Skipped optional questions & Not sure advance cleanly without storing blank profile updates, and saved User never mutates automatically', async () => {
            const startRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Expand my retail business'
            }, { Authorization: `Bearer ${sparseToken}` });
            const sessionId = startRes.body.sessionId;
            createdSessionIds.push(sessionId);

            // Answer Q1 with Not sure
            const a1 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: SPECIAL_VALUES.NOT_SURE
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(a1.status, 200);

            // Skip Q2 (businessType)
            const q2Id = a1.body.currentQuestion.questionId;
            const a2 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: q2Id,
                skipped: true
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(a2.status, 200);

            // Answer next question (purpose or state) with concrete value (e.g. Maharashtra if state, or Working capital)
            if (a2.body.currentQuestion) {
                const q3Id = a2.body.currentQuestion.questionId;
                const a3 = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                    sessionId,
                    questionId: q3Id,
                    skipped: true
                }, { Authorization: `Bearer ${sparseToken}` });
                assert.strictEqual(a3.status, 200);
            }

            const comp = await makeRequest('POST', '/api/recommendations/clarify/complete', {
                sessionId,
                useRag: false
            }, { Authorization: `Bearer ${sparseToken}` });
            assert.strictEqual(comp.status, 200);

            // Profile save candidates must NOT include skipped or Not sure answers
            const candidates = comp.body.clarificationSession.profileSaveCandidates;
            assert.strictEqual(candidates.some(c => c.field === 'occupation' || c.field === q2Id), false);

            // Verify DB User remained untouched
            const dbUserAfter = await User.findById(sparseUser._id).lean();
            assert.strictEqual(dbUserAfter.occupation, 'Unknown');
            assert.strictEqual(dbUserAfter.businessType, undefined);
            assert.strictEqual(dbUserAfter.state, undefined);
        });

        await test('Enforces session ownership (403), invalid sessionId (400), and missing session (404)', async () => {
            const sRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Expand my shop'
            }, { Authorization: `Bearer ${sparseToken}` });
            const sparseSessionId = sRes.body.sessionId;
            createdSessionIds.push(sparseSessionId);

            // Cross-user access denied
            const crossGet = await makeRequest('GET', `/api/recommendations/clarify/${sparseSessionId}`, null, {
                Authorization: `Bearer ${completeToken}`
            });
            assert.strictEqual(crossGet.status, 403);
            assert.strictEqual(crossGet.body.code, 'CLARIFICATION_SESSION_FORBIDDEN');

            const crossAns = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId: sparseSessionId,
                questionId: 'occupation',
                selectedValue: 'Farmer'
            }, { Authorization: `Bearer ${completeToken}` });
            assert.strictEqual(crossAns.status, 403);

            // Malformed sessionId -> 400
            const badId = await makeRequest('GET', '/api/recommendations/clarify/bad!id', null, {
                Authorization: `Bearer ${sparseToken}`
            });
            assert.strictEqual(badId.status, 400);

            // Nonexistent sessionId -> 404
            const missing = await makeRequest('GET', '/api/recommendations/clarify/cs_00000000000000000000', null, {
                Authorization: `Bearer ${sparseToken}`
            });
            assert.strictEqual(missing.status, 404);
        });

        await test('Abandoned clarification session expires deterministically with HTTP 410', async () => {
            const sRes = await makeRequest('POST', '/api/recommendations/clarify/start', {
                requirement: 'Expand my shop'
            }, { Authorization: `Bearer ${sparseToken}` });
            const sessionId = sRes.body.sessionId;
            createdSessionIds.push(sessionId);

            await ClarificationSession.updateOne(
                { sessionId },
                { $set: { expiresAt: new Date(Date.now() - 5000) } }
            );

            const expiredAns = await makeRequest('POST', '/api/recommendations/clarify/answer', {
                sessionId,
                questionId: 'occupation',
                selectedValue: 'Farmer'
            }, { Authorization: `Bearer ${sparseToken}` });

            assert.strictEqual(expiredAns.status, 410);
            assert.strictEqual(expiredAns.body.code, 'CLARIFICATION_SESSION_EXPIRED');
        });
    } finally {
        if (createdSessionIds.length > 0) {
            await ClarificationSession.deleteMany({ sessionId: { $in: createdSessionIds } });
        }
        if (createdUserIds.length > 0) {
            await User.deleteMany({ _id: { $in: createdUserIds } });
        }
        await mongoose.disconnect();
        await new Promise((resolve) => server.close(resolve));
    }

    console.log(`\nClarification Engine Test Summary: ${passed} passed, ${failed} failed\n`);
    process.exit(failed > 0 ? 1 : 0);
}

runTests().catch(async (err) => {
    console.error('Unhandled Clarification Engine test suite error:', err);
    try { await mongoose.disconnect(); } catch (_e) {}
    if (server) server.close();
    process.exit(1);
});
