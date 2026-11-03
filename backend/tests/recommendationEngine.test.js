/**
 * Comprehensive Milestone 3A Test Suite: Intelligent Scheme Recommendation Engine (SIH26092)
 *
 * Covers every requirement & edge case:
 * 1. Business expansion requirements
 * 2. Education assistance requirements
 * 3. Agriculture & allied requirements
 * 4. Unknown / missing occupation handling
 * 5. Missing income handling (does not reject or fabricate eligibility)
 * 6. Missing state handling (does not reject Central/State records; flags geographic uncertainty)
 * 7. Unknown jurisdiction handling (preserved cleanly as uncertain / ranked below known jurisdiction)
 * 8. Schemes with empty eligibility criteria (eligibilityStatus = 'Not yet assessed')
 * 9. Unverified scheme records (verificationStatus = 'Unverified', never marked Verified Eligible)
 * 10. Strict separation of Relevance Assessment vs Eligibility Assessment (including future Verified rules)
 * 11. Zero fabricated percentages (`matchPercentage`), probability claims, or invented financial benefits
 * 12. Security: No cross-user profile access (ignoring body/query userId overrides; unauthenticated rejected 401)
 * 13. Empty result handling (out-of-domain requirements & blank profiles)
 * 14. Input validation errors (HTTP 400) & DB disconnection handling (HTTP 503)
 * 15. RAG compatibility & fail-soft resilience (RAG timeout/error falls back cleanly to MongoDB; RAG never alters eligibility)
 * 16. Authenticated HTTP GET & POST /api/recommendations end-to-end against MongoDB Atlas `jansaarthi`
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
const { generateRecommendations } = require('../src/services/recommendation');
const { evaluateEligibility } = require('../src/services/recommendation/eligibilityEvaluator');
const { evaluateGeographicCompatibility } = require('../src/services/recommendation/candidateRetriever');
const { evaluateRelevance } = require('../src/services/recommendation/relevanceEvaluator');
const { evaluateOccupationAlignment } = require('../src/services/recommendation/occupationMatcher');
const { interpretRequirement } = require('../src/services/recommendation/requirementInterpreter');
const { rankRecommendations, boundedInternalScore } = require('../src/services/recommendation/resultRanker');
const {
    RELEVANCE_CLASSIFICATION,
    ELIGIBILITY_STATUS,
    RANKING_WEIGHTS,
    PURPOSE_SUBCOMPONENT_CAPS,
    PROFILE_CONTEXT_SUBCOMPONENT_CAPS,
    TOTAL_SCORE_MAX,
    OCCUPATION_ALIGNMENT_STATUS
} = require('../src/services/recommendation/constants');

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

function assertNoForbiddenFakeFields(recItem) {
    assert.strictEqual(recItem.matchPercentage, undefined, 'Must not fabricate matchPercentage');
    assert.strictEqual(recItem.internalScore, undefined, 'Must not expose internalScore');
    assert.strictEqual(recItem.score, undefined, 'Must not expose numeric score');
    assert.strictEqual(recItem.maxAmountText, undefined, 'Must not fabricate maxAmountText');
    assert.strictEqual(recItem.interestRate, undefined, 'Must not fabricate interestRate');
    assert.strictEqual(recItem.subsidyText, undefined, 'Must not fabricate subsidyText');
    assert.notStrictEqual(recItem.eligibilityStatus, 'Eligible', 'Legacy optimistic Eligible label prohibited');
}

async function runTests() {
    console.log('\n=== JANSAARTHI Recommendation Engine Test Suite (Milestone 3A) ===\n');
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

    // Ensure DB starts disconnected for 503 test first, then connect for integration tests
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

    try {
        // ---------------------------------------------------------------------
        // 1. Offline DB & Auth Guard Tests
        // ---------------------------------------------------------------------
        await test('GET /api/recommendations returns HTTP 503 when MongoDB is disconnected', async () => {
            const res = await makeRequest('GET', '/api/recommendations');
            assert.strictEqual(res.status, 503);
            assert.strictEqual(res.body.code, 'DATABASE_UNAVAILABLE');
        });

        // Connect cleanly to MongoDB for unit + integration tests
        await mongoose.connect(process.env.MONGODB_URI, {
            dbName: process.env.MONGODB_DB_NAME || 'jansaarthi'
        });

        await test('GET and POST /api/recommendations require JWT authentication (HTTP 401 without token)', async () => {
            const gRes = await makeRequest('GET', '/api/recommendations');
            assert.strictEqual(gRes.status, 401);

            const pRes = await makeRequest('POST', '/api/recommendations', { requirement: 'business loan' });
            assert.strictEqual(pRes.status, 401);
        });

        // Create temporary test users in MongoDB (cleaned up in finally)
        const bizUser = await User.create({
            name: 'M3A Biz User',
            mobile: '9998880001',
            email: 'm3a.biz.0001@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            age: 32,
            gender: 'Female',
            state: 'Gujarat',
            district: 'Ahmedabad',
            occupation: 'Shopkeeper',
            businessType: 'Retail Kirana Store',
            purpose: 'Expand my retail business with working capital',
            annualFamilyIncome: 250000,
            verificationDocType: 'Aadhaar',
            verificationDocUrl: 'https://example.com/temp-a.png'
        });
        createdUserIds.push(bizUser._id);
        const bizToken = jwt.sign({ userId: String(bizUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        const minimalUser = await User.create({
            name: 'M3A Minimal User',
            mobile: '9998880002',
            email: 'm3a.minimal.0002@jansaarthi.test',
            passwordHash: 'hashed_dummy',
            occupation: 'Unknown'
            // Intentionally omits state, age, annualFamilyIncome, purpose
        });
        createdUserIds.push(minimalUser._id);
        const minimalToken = jwt.sign({ userId: String(minimalUser._id) }, JWT_SECRET, { expiresIn: '1h' });

        // ---------------------------------------------------------------------
        // 2. Core Recommendation Domains (Business, Education, Agriculture)
        // ---------------------------------------------------------------------
        await test('Recommends Business & Entrepreneurship schemes for business expansion requirement', async () => {
            const res = await makeRequest('GET', '/api/recommendations?useRag=false', null, {
                Authorization: `Bearer ${bizToken}`
            });
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.status, 'success');
            assert.strictEqual(res.body.recommendations.length > 0, true);

            const ids = res.body.recommendations.map(r => r.schemeId);
            assert.strictEqual(ids.includes('SCH002') || ids.includes('SCH004'), true, 'Expected Mudra or PMEGP for retail shop expansion');

            for (const rec of res.body.recommendations) {
                assertNoForbiddenFakeFields(rec);
                assert.strictEqual(rec.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
                assert.strictEqual(rec.verificationStatus, 'Unverified');
                assert.strictEqual(
                    [RELEVANCE_CLASSIFICATION.RELEVANT, RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT].includes(rec.relevanceClassification),
                    true
                );
                assert.strictEqual(Array.isArray(rec.reasons) && rec.reasons.length > 0, true);
                assert.strictEqual(Array.isArray(rec.missingInformation) && rec.missingInformation.length > 0, true);
                assert.ok(rec.sourceMetadata && 'catalogueSource' in rec.sourceMetadata);
                assert.strictEqual(rec.sourceMetadata.sourceUrl, null);
            }
        });

        await test('Recommends Education & Learning schemes for education assistance requirement via POST', async () => {
            const res = await makeRequest('POST', '/api/recommendations', {
                requirement: 'Need college scholarship for postgraduate technical education',
                occupation: 'Student',
                educationLevel: 'Postgraduate',
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.recommendations.length > 0, true);

            const hasEducationCategory = res.body.recommendations.some(r => r.category === 'Education & Learning');
            assert.strictEqual(hasEducationCategory, true);
            assert.strictEqual(res.body.recommendations[0].eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
        });

        await test('Recommends Agriculture schemes for farmer crop/irrigation requirement', async () => {
            const res = await makeRequest('POST', '/api/recommendations', {
                requirement: 'Crop insurance and irrigation assistance for farming',
                occupation: 'Farmer',
                areaType: 'Rural',
                state: 'Gujarat',
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.recommendations.length > 0, true);
            assert.strictEqual(res.body.recommendations[0].category, 'Agriculture, Rural & Environment');

            const agriIds = res.body.recommendations.map(r => r.schemeId);
            assert.strictEqual(
                agriIds.includes('SCH023') || agriIds.includes('SCH024') || agriIds.includes('SCH021'),
                true
            );
            // Haryana-only schemes (SCH089..SCH091) must NOT appear for Gujarat farmer
            const haryanaIds = res.body.recommendations.filter(r => ['SCH089', 'SCH090', 'SCH091'].includes(r.schemeId));
            assert.strictEqual(haryanaIds.length, 0);
        });

        // ---------------------------------------------------------------------
        // 3. Edge Cases: Unknown Occupation, Missing Income, Missing State, Unknown Jurisdiction
        // ---------------------------------------------------------------------
        await test('Handles Unknown occupation, missing income, and missing state honestly without rejection', async () => {
            const res = await makeRequest('POST', '/api/recommendations', {
                requirement: 'Need micro-enterprise credit loan to start a small craft workshop',
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.recommendations.length > 0, true);
            const first = res.body.recommendations[0];
            assert.strictEqual(first.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);

            const missingJoined = first.missingInformation.join(' | ');
            assert.strictEqual(missingJoined.includes('User state not provided'), true);
            assert.strictEqual(missingJoined.includes('User occupation unknown or not provided'), true);
            assert.strictEqual(missingJoined.includes('Annual family income not provided'), true);
            assertNoForbiddenFakeFields(first);
        });

        await test('Preserves unknown jurisdiction honestly and ranks known jurisdiction higher (unit)', async () => {
            const res = await generateRecommendations({
                userId: String(bizUser._id),
                requestInput: { requirement: 'Micro-enterprise credit business loan', state: 'Gujarat' },
                options: { useRag: false, limit: 5 },
                dependencies: {
                    retrieveRagHints: async () => ({ ragStatus: 'skipped', hintsById: new Map() }),
                    retrieveCandidates: async () => ([
                        {
                            geoMatchType: 'unknown_jurisdiction',
                            scheme: {
                                schemeId: 'SCH_UNK',
                                schemeName: 'Unknown Jurisdiction Enterprise Credit Loan',
                                category: 'Business & Entrepreneurship',
                                governmentLevel: 'unknown',
                                applicableStates: [],
                                targetGroupOrPurpose: 'Micro-enterprise credit',
                                eligibilityCriteria: [],
                                eligibilityVerificationStatus: 'Unverified',
                                verificationStatus: 'Unverified',
                                schemeStatus: 'unknown',
                                applicationStatus: 'unknown',
                                dataCompleteness: { hasVerifiedEligibility: false }
                            }
                        },
                        {
                            geoMatchType: 'central_unconfirmed_states',
                            scheme: {
                                schemeId: 'SCH002',
                                schemeName: 'Pradhan Mantri Mudra Yojana',
                                category: 'Business & Entrepreneurship',
                                governmentLevel: 'Central',
                                applicableStates: [],
                                targetGroupOrPurpose: 'Micro-enterprise credit',
                                eligibilityCriteria: [],
                                eligibilityVerificationStatus: 'Unverified',
                                verificationStatus: 'Unverified',
                                schemeStatus: 'unknown',
                                applicationStatus: 'unknown',
                                dataCompleteness: { hasVerifiedEligibility: false }
                            }
                        }
                    ])
                }
            });

            assert.strictEqual(res.recommendations.length, 2);
            // Known Central jurisdiction ranks ahead of unknown jurisdiction
            assert.strictEqual(res.recommendations[0].schemeId, 'SCH002');
            const unknownRec = res.recommendations.find(r => r.schemeId === 'SCH_UNK');
            assert.strictEqual(unknownRec.governmentLevel, 'unknown');
            assert.strictEqual(
                unknownRec.missingInformation.some(m => m.toLowerCase().includes('government jurisdiction')),
                true
            );
            // Never assumes Central [] equals All India
            const geoCentral = evaluateGeographicCompatibility({ governmentLevel: 'Central', applicableStates: [] }, 'Gujarat');
            assert.strictEqual(geoCentral.matchType, 'central_unconfirmed_states');
        });

        // ---------------------------------------------------------------------
        // 4. Strict Eligibility vs Relevance Separation (Unverified & Verified Checks)
        // ---------------------------------------------------------------------
        await test('Keeps Relevance and Eligibility separate for Unverified and Verified rule sets', async () => {
            // Unverified scheme with populated dummy eligibility text still MUST NOT say Verified Eligible
            const unverifiedElig = evaluateEligibility({
                verificationStatus: 'Unverified',
                eligibilityVerificationStatus: 'Unverified',
                eligibilityCriteria: ['Annual income below INR 300000'],
                dataCompleteness: { hasVerifiedEligibility: false }
            }, { age: 25, annualFamilyIncome: 100000 });
            assert.strictEqual(unverifiedElig.status, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);

            // Verified scheme exceeding verified income threshold -> Verified Ineligible
            const verifiedInelig = evaluateEligibility({
                verificationStatus: 'Verified',
                eligibilityVerificationStatus: 'Verified',
                eligibilityCriteria: ['Annual family income below INR 300000'],
                incomeCriteria: { maxIncome: 300000 },
                dataCompleteness: { hasVerifiedEligibility: true }
            }, { age: 25, annualFamilyIncome: 500000 });
            assert.strictEqual(verifiedInelig.status, ELIGIBILITY_STATUS.VERIFIED_INELIGIBLE);

            // Verified scheme matching verified rules -> Verified Eligible
            const verifiedOk = evaluateEligibility({
                verificationStatus: 'Verified',
                eligibilityVerificationStatus: 'Verified',
                eligibilityCriteria: ['Annual family income below INR 300000'],
                incomeCriteria: { maxIncome: 300000 },
                dataCompleteness: { hasVerifiedEligibility: true }
            }, { age: 25, annualFamilyIncome: 200000 });
            assert.strictEqual(verifiedOk.status, ELIGIBILITY_STATUS.VERIFIED_ELIGIBLE);

            // Verified scheme with missing income -> Unable to determine
            const verifiedMissing = evaluateEligibility({
                verificationStatus: 'Verified',
                eligibilityVerificationStatus: 'Verified',
                eligibilityCriteria: ['Annual family income below INR 300000'],
                incomeCriteria: { maxIncome: 300000 },
                dataCompleteness: { hasVerifiedEligibility: true }
            }, { age: 25, annualFamilyIncome: null });
            assert.strictEqual(verifiedMissing.status, ELIGIBILITY_STATUS.UNABLE_TO_DETERMINE);
        });

        // ---------------------------------------------------------------------
        // 5. Security: No Cross-User Profile Access & Validation Errors
        // ---------------------------------------------------------------------
        await test('Prevents cross-user profile access even if caller passes another userId or mobile in body', async () => {
            // Token belongs to minimalUser (name/mobile not exposed, Gujarat business purpose NOT leaked)
            const res = await makeRequest('POST', '/api/recommendations', {
                userId: String(bizUser._id),
                mobile: '9998880001',
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(res.status, 200);
            // Because minimalUser has NO purpose and occupation is Unknown, engine returns 0 (does NOT read bizUser!)
            assert.strictEqual(res.body.totalRecommendations, 0);
            assert.strictEqual(res.body.profileSummary.purpose, null);
            assert.strictEqual(res.body.profileSummary.mobile, undefined);
        });

        await test('Validates malformed inputs cleanly with HTTP 400', async () => {
            const badLimit = await makeRequest('GET', '/api/recommendations?limit=-5', null, {
                Authorization: `Bearer ${bizToken}`
            });
            assert.strictEqual(badLimit.status, 400);
            assert.strictEqual(badLimit.body.code, 'INVALID_RECOMMENDATION_INPUT');

            const badIncome = await makeRequest('POST', '/api/recommendations', {
                requirement: 'business loan',
                annualFamilyIncome: -1000
            }, {
                Authorization: `Bearer ${bizToken}`
            });
            assert.strictEqual(badIncome.status, 400);
            assert.strictEqual(badIncome.body.code, 'INVALID_RECOMMENDATION_INPUT');
        });

        // ---------------------------------------------------------------------
        // 6. Empty Results & RAG Fail-Soft / Non-Authoritative Behavior
        // ---------------------------------------------------------------------
        await test('Handles out-of-domain queries and blank profiles with honest empty recommendations', async () => {
            const blankRes = await makeRequest('GET', '/api/recommendations', null, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(blankRes.status, 200);
            assert.strictEqual(blankRes.body.totalRecommendations, 0);
            assert.deepStrictEqual(blankRes.body.recommendations, []);
            assert.strictEqual(typeof blankRes.body.emptyReason, 'string');

            const oodRes = await makeRequest('POST', '/api/recommendations', {
                requirement: 'deep space warp propulsion nuclear spacecraft',
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(oodRes.status, 200);
            assert.strictEqual(oodRes.body.totalRecommendations, 0);
            assert.deepStrictEqual(oodRes.body.recommendations, []);
        });

        await test('Assigns Insufficient information classification when signal or jurisdiction metadata is weak', async () => {
            const out = await generateRecommendations({
                userId: String(minimalUser._id),
                requestInput: { annualFamilyIncome: 120000, businessType: 'Enterprise' }, // No explicit stated requirement text & unknown occupation
                options: { useRag: false, limit: 5 }
            });
            assert.strictEqual(out.status, 'success');
            assert.strictEqual(out.recommendations.length > 0, true);
            for (const rec of out.recommendations) {
                assert.strictEqual(rec.relevanceClassification, RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO);
                assert.strictEqual(rec.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
            }
        });

        await test('End-to-end live Python RAG + MongoDB recommendation integration works when useRag=true', async () => {
            const res = await makeRequest('POST', '/api/recommendations', {
                requirement: 'Pradhan Mantri Mudra Yojana for micro enterprise expansion',
                occupation: 'Shopkeeper',
                state: 'Gujarat',
                limit: 3,
                useRag: true
            }, {
                Authorization: `Bearer ${bizToken}`
            });
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.status, 'success');
            assert.strictEqual(['applied', 'unavailable', 'no_context'].includes(res.body.interpretedRequirement.ragStatus), true);
            assert.strictEqual(res.body.recommendations.length > 0, true);
            assert.strictEqual(res.body.recommendations[0].schemeId, 'SCH002');
            assert.strictEqual(res.body.recommendations[0].eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
        });

        await test('Handles RAG unavailability gracefully without breaking recommendations or eligibility separation', async () => {
            const out = await generateRecommendations({
                userId: String(bizUser._id),
                requestInput: { requirement: 'Micro-enterprise credit' },
                options: { useRag: true, limit: 3 },
                dependencies: {
                    retrieveRagHints: async () => ({ ragStatus: 'unavailable', hintsById: new Map() })
                }
            });
            assert.strictEqual(out.status, 'success');
            assert.strictEqual(out.interpretedRequirement.ragStatus, 'unavailable');
            assert.strictEqual(out.recommendations.length > 0, true);
            assert.strictEqual(out.recommendations[0].eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
        });

        await test('RAG canonical ID hints augment retrieval while preserving DB verification and eligibility rules', async () => {
            const out = await generateRecommendations({
                userId: String(bizUser._id),
                requestInput: { requirement: 'Micro-enterprise credit' },
                options: { useRag: true, limit: 5 },
                dependencies: {
                    retrieveRagHints: async () => ({
                        ragStatus: 'applied',
                        hintsById: new Map([
                            ['SCH002', { schemeId: 'SCH002', score: 0.91 }]
                        ])
                    })
                }
            });
            assert.strictEqual(out.interpretedRequirement.ragStatus, 'applied');
            const mudra = out.recommendations.find(r => r.schemeId === 'SCH002');
            assert.ok(mudra, 'Expected SCH002 retrieved cleanly');
            assert.strictEqual(mudra.verificationStatus, 'Unverified');
            assert.strictEqual(mudra.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
            assert.strictEqual(mudra.reasons.some(r => r.includes('semantic/hybrid scheme search')), true);
        });

        // ---------------------------------------------------------------------
        // 7. Milestone 3A.1: Scoring Boundaries & Strict Occupation Accuracy
        // ---------------------------------------------------------------------
        await test('Enforces strict dimension caps and 100-point total ceiling without overflowing subcomponents', async () => {
            const overloadedUser = {
                age: 35,
                gender: 'Female',
                state: 'Gujarat',
                areaType: 'Rural',
                scCategory: 'SC',
                occupation: 'Rural Artisan Handloom Weaver Entrepreneur',
                purpose: 'rural artisan handloom weaver sc women enterprise credit working capital innovation startup loan'
            };
            const overloadedScheme = {
                schemeId: 'SCH_OVER',
                schemeName: 'Rural Women SC Artisan Handloom Weaver Enterprise Credit Startup Innovation Working Capital Scheme',
                category: 'Business & Entrepreneurship',
                targetGroupOrPurpose: 'Micro-enterprise self-employment artisan handloom weaver sc women rural enterprise credit startup innovation loan working capital',
                governmentLevel: 'Central',
                applicableStates: ['Gujarat'],
                verificationStatus: 'Unverified',
                schemeStatus: 'unknown',
                applicationStatus: 'unknown',
                dataCompleteness: { hasVerifiedEligibility: false }
            };
            const interp = interpretRequirement(overloadedUser, {});
            const relMax = evaluateRelevance({
                scheme: overloadedScheme,
                geoMatchType: 'exact_state',
                userProfile: overloadedUser,
                interpretation: interp,
                ragHint: { schemeId: 'SCH_OVER', score: 99 } // deliberately out-of-range >1 score
            });

            // Subcomponents cannot exceed their individual declared caps
            assert.strictEqual(
                relMax.subcomponents.purpose.categoryScore <= PURPOSE_SUBCOMPONENT_CAPS.CATEGORY_ALIGNMENT,
                true
            );
            assert.strictEqual(
                relMax.subcomponents.purpose.directTokenScore <= PURPOSE_SUBCOMPONENT_CAPS.DIRECT_AND_BROAD_TOKENS,
                true
            );
            assert.strictEqual(
                relMax.subcomponents.purpose.expandedTermScore <= PURPOSE_SUBCOMPONENT_CAPS.EXPANDED_DOMAIN_TERMS,
                true
            );
            assert.strictEqual(
                relMax.subcomponents.profileContext.areaScore <= PROFILE_CONTEXT_SUBCOMPONENT_CAPS.AREA_TYPE,
                true
            );
            assert.strictEqual(
                relMax.subcomponents.profileContext.socialScore <= PROFILE_CONTEXT_SUBCOMPONENT_CAPS.SOCIAL_CATEGORY,
                true
            );
            assert.strictEqual(
                relMax.subcomponents.profileContext.genderScore <= PROFILE_CONTEXT_SUBCOMPONENT_CAPS.GENDER_TARGET,
                true
            );

            assert.strictEqual(relMax.dimensions.purposeScore, RANKING_WEIGHTS.PURPOSE_INTENT_MAX);
            assert.strictEqual(relMax.dimensions.occupationScore, RANKING_WEIGHTS.OCCUPATION_MAX);
            assert.strictEqual(relMax.dimensions.geographyScore, RANKING_WEIGHTS.GEOGRAPHY_MAX);
            assert.strictEqual(relMax.dimensions.ragBonus, RANKING_WEIGHTS.RAG_SEMANTIC_BONUS_MAX);
            assert.strictEqual(relMax.dimensions.profileContextScore, RANKING_WEIGHTS.PROFILE_CONTEXT_MAX);
            assert.strictEqual(relMax.internalScore, TOTAL_SCORE_MAX);
            assert.strictEqual(TOTAL_SCORE_MAX, 100);

            // Negative or NaN RAG score still bounded in [4, 12]
            const relNegRag = evaluateRelevance({
                scheme: overloadedScheme,
                geoMatchType: 'central_unconfirmed_states',
                userProfile: overloadedUser,
                interpretation: interp,
                ragHint: { schemeId: 'SCH_OVER', score: -5 }
            });
            assert.strictEqual(relNegRag.dimensions.ragBonus, 4);
            assert.strictEqual(boundedInternalScore({ relevance: { internalScore: 180 } }), 100);
            assert.strictEqual(boundedInternalScore({ relevance: { internalScore: -10 } }), 0);

            const sortedRank = rankRecommendations([
                {
                    scheme: { schemeId: 'SCH_A', governmentLevel: 'Central', verificationStatus: 'Unverified' },
                    relevance: { relevanceClassification: RELEVANCE_CLASSIFICATION.RELEVANT, internalScore: 500 }
                },
                {
                    scheme: { schemeId: 'SCH_B', governmentLevel: 'Central', verificationStatus: 'Unverified' },
                    relevance: { relevanceClassification: RELEVANCE_CLASSIFICATION.RELEVANT, internalScore: 95 }
                }
            ]);
            assert.strictEqual(sortedRank[0].scheme.schemeId, 'SCH_A');
        });

        await test('Permanent retail shopkeeper & kirana owner do NOT match PM SVANidhi street vendor target', async () => {
            const kiranaRes = await makeRequest('POST', '/api/recommendations', {
                occupation: 'Kirana shop owner',
                businessType: 'Retail Kirana Store',
                purpose: 'Working capital for business expansion',
                limit: 25,
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(kiranaRes.status, 200);
            assert.strictEqual(kiranaRes.body.recommendations.length > 0, true);

            const topIds = kiranaRes.body.recommendations.slice(0, 2).map(r => r.schemeId);
            assert.strictEqual(topIds.includes('SCH002') || topIds.includes('SCH004'), true);
            assert.notStrictEqual(kiranaRes.body.recommendations[0].schemeId, 'SCH005');

            const svanidhi = kiranaRes.body.recommendations.find(r => r.schemeId === 'SCH005');
            assert.ok(svanidhi, 'PM SVANidhi should not be discarded when working-capital purpose aligns pending clarification');
            assert.strictEqual(svanidhi.relevanceClassification, RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT);
            assert.strictEqual(svanidhi.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.CLARIFICATION_REQUIRED);
            assert.strictEqual(svanidhi.occupationAssessment.clarificationRequired, true);
            assert.strictEqual(svanidhi.occupationAssessment.schemeRecordedTarget, 'Street vendor working capital');
            assert.strictEqual(
                svanidhi.matchingProfileFactors.some(f => f.field === 'occupation'),
                false,
                'Shopkeeper must NEVER receive an occupation match factor on PM SVANidhi'
            );
            const joinedText = [...svanidhi.reasons, ...svanidhi.missingInformation].join(' ');
            assert.strictEqual(joinedText.includes('Street vendor working capital'), true);
            assert.strictEqual(joinedText.toLowerCase().includes('clarification'), true);
            assert.strictEqual(svanidhi.reasons.some(r => /matches your occupation/i.test(r)), false);
            assertNoForbiddenFakeFields(svanidhi);

            // Also verify Permanent retail shopkeeper
            const permRes = await generateRecommendations({
                userId: String(bizUser._id),
                requestInput: {
                    occupation: 'Permanent retail shopkeeper',
                    businessType: 'Fixed Retail Shop',
                    requirement: 'Working capital for business expansion',
                    areaType: 'Urban'
                },
                options: { useRag: false, limit: 25 }
            });
            const permTop = permRes.recommendations[0];
            assert.notStrictEqual(permTop.schemeId, 'SCH005');
            assert.strictEqual(permTop.relevanceClassification, RELEVANCE_CLASSIFICATION.RELEVANT);
            const permSvanidhi = permRes.recommendations.find(r => r.schemeId === 'SCH005');
            assert.ok(permSvanidhi, 'Permanent retail shopkeeper retains PM SVANidhi as Potentially relevant pending clarification');
            assert.strictEqual(permSvanidhi.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.CLARIFICATION_REQUIRED);
            assert.strictEqual(permSvanidhi.relevanceClassification, RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT);
            assert.strictEqual(permSvanidhi.matchingProfileFactors.some(f => f.field === 'areaType' || f.field === 'occupation'), false);
        });

        await test('Street vendor strictly matches PM SVANidhi and ranks it top as Relevant to the stated goal', async () => {
            const vendorRes = await makeRequest('POST', '/api/recommendations', {
                occupation: 'Street Vendor',
                purpose: 'Need working capital loan for roadside vending cart',
                areaType: 'Urban',
                state: 'Maharashtra',
                limit: 5,
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(vendorRes.status, 200);
            assert.strictEqual(vendorRes.body.recommendations.length > 0, true);
            const top = vendorRes.body.recommendations[0];
            assert.strictEqual(top.schemeId, 'SCH005');
            assert.strictEqual(top.relevanceClassification, RELEVANCE_CLASSIFICATION.RELEVANT);
            assert.strictEqual(top.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.MATCHED);
            assert.strictEqual(top.occupationAssessment.clarificationRequired, false);
            assert.strictEqual(top.matchingProfileFactors.some(f => f.field === 'occupation'), true);
            assert.strictEqual(top.reasons.some(r => r.includes('Street vendor working capital')), true);
            assertNoForbiddenFakeFields(top);
        });

        await test('Handles partial/ambiguous occupation and Unknown occupation without claiming unverified matches', async () => {
            // 1. Ambiguous 'Vendor' querying working capital does NOT auto-assume street vendor
            const ambiguousVendor = await generateRecommendations({
                userId: String(minimalUser._id),
                requestInput: {
                    occupation: 'Vendor',
                    requirement: 'Need working capital credit for business'
                },
                options: { useRag: false, limit: 10 }
            });
            const sv = ambiguousVendor.recommendations.find(r => r.schemeId === 'SCH005');
            assert.ok(sv);
            assert.strictEqual(sv.occupationAssessment.status, OCCUPATION_ALIGNMENT_STATUS.CLARIFICATION_REQUIRED);
            assert.strictEqual(sv.occupationAssessment.clarificationRequired, true);
            assert.strictEqual(sv.relevanceClassification, RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT);
            assert.strictEqual(sv.matchingProfileFactors.some(f => f.field === 'occupation'), false);

            // 2. Partial occupation without explicit purpose stays cautious (never Relevant)
            const partialNoPurpose = await generateRecommendations({
                userId: String(minimalUser._id),
                requestInput: { occupation: 'Retail' },
                options: { useRag: false, limit: 5 }
            });
            assert.strictEqual(partialNoPurpose.recommendations.length > 0, true);
            for (const rec of partialNoPurpose.recommendations) {
                assert.notStrictEqual(rec.relevanceClassification, RELEVANCE_CLASSIFICATION.RELEVANT);
                assert.strictEqual(rec.occupationAssessment.clarificationRequired, true);
            }

            // 3. Farmer vs fisheries & Student gender gate checks
            const cropFarmerVsFisheries = evaluateOccupationAlignment({
                scheme: { schemeName: 'PMMSY Hatcheries', targetGroupOrPurpose: 'Fisheries entrepreneurship' },
                userProfile: { occupation: 'Farmer', gender: 'Male' }
            });
            assert.strictEqual(cropFarmerVsFisheries.status, OCCUPATION_ALIGNMENT_STATUS.CLARIFICATION_REQUIRED);
            assert.strictEqual(cropFarmerVsFisheries.occupationScore, 0);

            const maleStudentRes = await makeRequest('POST', '/api/recommendations', {
                occupation: 'Student',
                gender: 'Male',
                educationLevel: 'Postgraduate',
                requirement: 'Technical education scholarship for postgraduate college studies',
                limit: 5,
                useRag: false
            }, {
                Authorization: `Bearer ${minimalToken}`
            });
            assert.strictEqual(maleStudentRes.status, 200);
            assert.strictEqual(maleStudentRes.body.recommendations.some(r => r.schemeId === 'SCH058'), false);
        });

        await test('RAG bonus without strong profile/purpose evidence remains capped and Insufficient information', async () => {
            const weakOut = await generateRecommendations({
                userId: String(minimalUser._id),
                requestInput: {
                    state: 'Gujarat',
                    requirement: 'custom miscellaneous personal request' // non-domain tokens only
                },
                options: { useRag: true, limit: 5 },
                dependencies: {
                    retrieveRagHints: async () => ({
                        ragStatus: 'applied',
                        hintsById: new Map([
                            ['SCH002', { schemeId: 'SCH002', score: 0.99 }]
                        ])
                    })
                }
            });
            assert.strictEqual(weakOut.status, 'success');
            assert.strictEqual(weakOut.recommendations.length, 1);
            const rec = weakOut.recommendations[0];
            assert.strictEqual(rec.schemeId, 'SCH002');
            assert.strictEqual(rec.relevanceClassification, RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO);
            assert.strictEqual(rec.eligibilityStatus, ELIGIBILITY_STATUS.NOT_YET_ASSESSED);
            assert.strictEqual(rec.reasons.some(r => r.includes('Micro-enterprise credit')), true);
            assertNoForbiddenFakeFields(rec);

            // Direct unit boundary check: high RAG score + exact state match WITHOUT purpose/occupation still stays Insufficient information
            const unitWeak = evaluateRelevance({
                scheme: {
                    schemeId: 'SCH002',
                    schemeName: 'Pradhan Mantri Mudra Yojana',
                    category: 'Business & Entrepreneurship',
                    targetGroupOrPurpose: 'Micro-enterprise credit',
                    governmentLevel: 'Central',
                    applicableStates: ['Gujarat']
                },
                geoMatchType: 'exact_state',
                userProfile: { state: 'Gujarat', occupation: 'Unknown' },
                interpretation: {
                    effectiveQuery: 'miscellaneous request',
                    explicitQuery: 'miscellaneous request',
                    tokens: ['miscellaneous', 'request'],
                    detectedIntents: [],
                    targetCategories: [],
                    expandedTerms: ['miscellaneous', 'request'],
                    occupationSignal: null,
                    hasExplicitPurpose: true,
                    hasMeaningfulIntent: true
                },
                ragHint: { schemeId: 'SCH002', score: 0.99 }
            });
            assert.strictEqual(unitWeak.dimensions.ragBonus, 12);
            assert.strictEqual(unitWeak.dimensions.purposeScore, 0);
            assert.strictEqual(unitWeak.dimensions.occupationScore, 0);
            assert.strictEqual(unitWeak.relevanceClassification, RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO);
        });

    } finally {
        if (createdUserIds.length > 0 && mongoose.connection.readyState === 1) {
            await User.deleteMany({ _id: { $in: createdUserIds } });
        }
        if (mongoose.connection.readyState === 1) {
            await mongoose.disconnect();
        }
        server.close();
    }

    console.log(`\nRecommendation Engine Test Summary: ${passed} passed, ${failed} failed\n`);
    if (failed > 0) {
        process.exit(1);
    }
}

runTests();
