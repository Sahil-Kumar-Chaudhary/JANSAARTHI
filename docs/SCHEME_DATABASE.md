# 🏛️ JANSAARTHI AI — Central Government Scheme Database Specification

> **Milestone 1 & 1.1:** Centralized Government Scheme Database Architecture, Accuracy & Ingestion<br/>
> **Problem Statement:** SIH26092 | Smart India Hackathon 2026<br/>
> **Component:** Node.js Backend, MongoDB Atlas, and RAG Provenance Layer

---

## 1. Overview & Architecture

Milestone 1 & Milestone 1.1 establish a **production-grade, trustworthy MongoDB scheme database** while preserving 100% interoperability with the existing ONNX FastEmbed RAG engine:

- **Zero Fabricated Assumptions:** Missing lifecycle status (`schemeStatus`), missing jurisdiction (`governmentLevel`), and missing state coverage (`applicableStates`) remain `'unknown'` or `[]` rather than being assumed `Active`, `Central`, or `All India`.
- **Target Group Separated from Eligibility:** Purpose/beneficiary summaries reside in `targetGroupOrPurpose` / `targetGroups`; `eligibilityCriteria` remains `[]` until actual eligibility rules are curated and verified (`eligibilityVerificationStatus`).
- **Strict Source Traceability:** Distinguishes the catalogue aggregator (`sourcePlatform`, `catalogueSource`) from primary government sources (`sourceName`, `sourceUrl`) and application URLs (`officialApplicationUrl`, `officialGuidelinesUrl`). Bare homepage URLs such as `https://www.myscheme.gov.in` are rejected as individual scheme sources.
- **Explicit Completeness Flags:** Every scheme record exposes `dataCompleteness` boolean flags so client apps never treat missing information as qualifying proof.

```
       +-------------------------------------------------------------+
       |   Source Dataset: schemes.xlsx / scheme_metadata.json       |
       +-------------------------------------------------------------+
                                      |
                         (Safe Accuracy Sync CLI)
                       node scripts/import-schemes.js
                                      |
                     +----------------+----------------+
                     |                                 |
                     v                                 v
        +--------------------------+     +--------------------------+
        |   MongoDB Atlas Database |     |   FastEmbed ONNX Index   |
        |   Collection: `schemes`  |     |   `scheme_embeddings.npy`|
        |   100 Refined Records    |     |   384-dim Dense Vectors  |
        +--------------------------+     +--------------------------+
                     |                                 |
                     v                                 v
        +--------------------------+     +--------------------------+
        |  REST APIs: /api/schemes |     |  RAG Engine: /api/rag/ask|
        |  Search, Filter, Flags   |     |  Hybrid & Semantic Query |
        +--------------------------+     +--------------------------+
                     \                                 /
                      +---------------+---------------+
                                      |
                                      v
                       +-------------------------------+
                       |  Unified Android Application  |
                       |  (Consistent Scheme IDs)      |
                       +-------------------------------+
```

---

## 2. MongoDB Scheme Model (`backend/src/models/Scheme.js`)

```javascript
const schemeSchema = new mongoose.Schema({
    // Basic Information
    schemeId: { type: String, required: true, unique: true, uppercase: true, index: true },
    schemeName: { type: String, required: true, trim: true, index: true },
    shortDescription: { type: String, default: null },
    fullDescription: { type: String, default: null },
    category: { type: String, required: true, index: true },
    subcategory: { type: String, default: null },

    // Government Information (Never auto-assumed Central / All India)
    governmentLevel: { type: String, enum: ['Central', 'State', 'Union Territory', 'unknown'], default: 'unknown', index: true },
    ministry: { type: String, default: null, index: true },
    department: { type: String, default: null },
    applicableStates: { type: [String], default: [], index: true },
    implementingAgency: { type: String, default: null },

    // Beneficiary & Target Group Information (Separated from Eligibility)
    targetGroupOrPurpose: { type: String, default: null, index: true },
    targetBeneficiaries: { type: [String], default: [] },
    targetGroups: { type: [String], default: [] },
    occupation: { type: [String], default: [] },
    ageCriteria: { minAge: Number, maxAge: Number, description: String },
    incomeCriteria: { maxIncome: Number, currency: { type: String, default: 'INR' }, description: String },
    socialCategoryCriteria: { type: [String], default: [] },
    geographicalCriteria: { type: String, default: null },

    // Benefits
    benefitType: { type: String, default: null },
    minimumBenefit: { type: Number, default: null },
    maximumBenefit: { type: Number, default: null },
    subsidyDetails: { type: String, default: null },
    loanDetails: { type: String, default: null },
    interestDetails: { type: String, default: null },
    otherBenefits: { type: [String], default: [] },

    // Application & Official Eligibility Information
    requiredDocuments: { type: [String], default: [] },
    eligibilityCriteria: { type: [String], default: [] },
    eligibilityVerificationStatus: { type: String, enum: ['Verified', 'Partial', 'Unverified'], default: 'Unverified', index: true },
    applicationProcess: { type: String, default: null },
    officialApplicationUrl: { type: String, default: null },
    officialGuidelinesUrl: { type: String, default: null },

    // Verification, Lifecycle & Source Traceability
    schemeStatus: { type: String, enum: ['Active', 'Discontinued', 'Proposed', 'unknown'], default: 'unknown', index: true },
    applicationStatus: { type: String, enum: ['Open', 'Closed', 'Upcoming', 'unknown'], default: 'unknown', index: true },
    verificationStatus: { type: String, enum: ['Verified', 'Unverified', 'Pending Review'], default: 'Unverified', index: true },
    sourcePlatform: { type: String, default: null, index: true },
    catalogueSource: { type: String, default: null },
    sourceName: { type: String, default: null },
    sourceUrl: { type: String, default: null },
    lastUpdatedAt: { type: Date, default: null },
    lastVerifiedAt: { type: Date, default: null },

    // Data Completeness Flags (Auto-computed on validate/save & API output)
    dataCompleteness: {
        hasVerifiedEligibility: { type: Boolean, default: false },
        hasVerifiedBenefits: { type: Boolean, default: false },
        hasVerifiedDocuments: { type: Boolean, default: false },
        hasVerifiedApplicationProcess: { type: Boolean, default: false },
        hasOfficialApplicationUrl: { type: Boolean, default: false },
        hasVerifiedStatus: { type: Boolean, default: false },
        hasTraceableOfficialSource: { type: Boolean, default: false }
    },

    // Historical / Provenance & RAG Compatibility
    schemeLaunchDate: { type: String, default: null },
    dataStatus: { type: String, default: null },
    embeddingId: { type: String, default: null, index: true }
}, {
    timestamps: true,
    collection: 'schemes'
});
```

### Database Indexes
* **Full-Text Index (`SchemeTextIndex`):** Covers `schemeName` (weight 10), `category` (weight 5), `shortDescription` (weight 3), `ministry` (weight 2), and `targetBeneficiaries` (weight 2).
* **Field & Compound Filter Indexes:** `targetGroupOrPurpose`, `eligibilityVerificationStatus`, `sourcePlatform`, `{ category: 1, governmentLevel: 1, schemeStatus: 1 }`, `{ applicableStates: 1, schemeStatus: 1 }`, `{ governmentLevel: 1, schemeStatus: 1 }`.
* **Unique Key:** `schemeId: 1` enforces idempotency and rapid lookups.

---

## 3. Data Ingestion & Accuracy Sync CLI (`backend/scripts/import-schemes.js`)

### Execution Modes

#### 1. Dry-Run Mode (Default — Safe Inspection)
```powershell
node backend/scripts/import-schemes.js
# Or from backend/:
npm run import-schemes
```
* Validates all source records and checks completeness/traceability.
* **Writes zero records to MongoDB.**

#### 2. Apply Mode (Safe Idempotent Update)
```powershell
node backend/scripts/import-schemes.js --apply
```
* Verifies target database name matches `MONGODB_DB_NAME` (never writes to `test`).
* Sanitizes connection URIs in logs.
* Preserves manually curated `Verified` records while refining unverified catalog records.
* Preserves existing `users` documents without resetting the database.

---

## 4. Milestone 1.1 Data Accuracy Audit Results

| Metric | Result | Notes |
| :--- | :---: | :--- |
| **Records Inspected in MongoDB / Source** | **100** | `SCH001` through `SCH100` |
| **Records Needing Milestone 1.1 Corrections** | **100** | All 100 initial imports carried Milestone 1 assumptions (`Active`, `Target:` eligibility, generic `myScheme.gov.in` homepage URL) |
| **Valid Records** | **100** | Zero validation errors; zero duplicate IDs or names |
| **Jurisdiction Breakdown** | **83 Central / 17 State** | State schemes cover 8 states (`Gujarat`, `Haryana`, `Tamil Nadu`, `Kerala`, `Sikkim`, `Jharkhand`, `Madhya Pradesh`, `Assam`) |
| **Records with Complete Verified Eligibility** | **0** | Purpose stored accurately in `targetGroupOrPurpose`; `eligibilityCriteria: []` |
| **Records with Individually Traceable Official Sources** | **0** | Catalogue origin preserved in `sourcePlatform: "myScheme.gov.in"`; `sourceUrl: null` |

---

## 5. REST API Documentation

### 1. `GET /api/schemes`
Retrieves paginated, searchable, filterable government schemes from MongoDB.

#### Query Parameters
| Parameter | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `page` | Integer | `1` | Page number (min: 1) |
| `limit` | Integer | `10` | Page size (min: 1, max: 100) |
| `search` / `q` | String | - | Search across name, category, ministry, department, targetGroupOrPurpose |
| `category` | String | - | Filter by category |
| `governmentLevel`| String | - | `Central`, `State`, `Union Territory`, or `unknown` |
| `state` | String | - | Explicit state match (e.g. `Gujarat`, `Assam`) |
| `includeNational`| Boolean| `false` | Include records explicitly tagged `"All India"` when filtering by state |
| `schemeStatus` / `status` | String | - | `Active`, `Discontinued`, `Proposed`, or `unknown` |
| `applicationStatus`| String| - | `Open`, `Closed`, `Upcoming`, or `unknown` |
| `verificationStatus`| String| - | `Verified`, `Unverified`, or `Pending Review` |
| `eligibilityVerificationStatus`| String| - | `Verified`, `Partial`, or `Unverified` |
| `hasVerifiedEligibility`| Boolean | - | `true` or `false` |
| `hasTraceableOfficialSource`| Boolean | - | `true` or `false` |
| `sort` | String | `id_asc` | `id_asc`, `id_desc`, `name_asc`, `name_desc`, `newest` |

#### Example Response (HTTP 200 OK)
```json
{
  "status": "success",
  "total": 100,
  "page": 1,
  "limit": 1,
  "totalPages": 100,
  "data": [
    {
      "schemeId": "SCH001",
      "schemeName": "Pradhan Mantri Jan Dhan Yojana",
      "shortDescription": null,
      "fullDescription": null,
      "category": "Banking, Financial Services and Insurance",
      "governmentLevel": "Central",
      "ministry": "Ministry of Finance",
      "applicableStates": [],
      "targetGroupOrPurpose": "Financial inclusion",
      "targetBeneficiaries": ["Financial inclusion"],
      "targetGroups": ["Financial inclusion"],
      "eligibilityCriteria": [],
      "eligibilityVerificationStatus": "Unverified",
      "schemeStatus": "unknown",
      "applicationStatus": "unknown",
      "verificationStatus": "Unverified",
      "sourcePlatform": "myScheme.gov.in",
      "catalogueSource": "myScheme.gov.in",
      "sourceName": null,
      "sourceUrl": null,
      "officialApplicationUrl": null,
      "officialGuidelinesUrl": null,
      "dataCompleteness": {
        "hasVerifiedEligibility": false,
        "hasVerifiedBenefits": false,
        "hasVerifiedDocuments": false,
        "hasVerifiedApplicationProcess": false,
        "hasOfficialApplicationUrl": false,
        "hasVerifiedStatus": false,
        "hasTraceableOfficialSource": false
      },
      "schemeLaunchDate": "2014-08-28",
      "embeddingId": "scheme-SCH001",
      "id": "SCH001",
      "name": "Pradhan Mantri Jan Dhan Yojana",
      "purpose": "Financial inclusion"
    }
  ]
}
```

### 2. `GET /api/schemes/:id`
Retrieves a single scheme by canonical `schemeId` (`SCH001`) or MongoDB `_id`, returning `404` (`SCHEME_NOT_FOUND`) when missing.

---

## 6. RAG Interoperability & Synchronization Strategy

1. **Identifier Parity:** `schemeId` (`SCH001`) and `embeddingId` (`scheme-SCH001`) match FastEmbed ONNX metadata (`scheme_metadata.json`) 1:1.
2. **Non-Destructive Sync:** Applying Milestone 1.1 updates MongoDB in place via `import-schemes.js --apply` without rebuilding or altering the RAG vector index.

---

## 7. Automated Test Suite

Run all backend unit and integration tests:
```powershell
npm --prefix backend test
```

### Latest Test Execution Summary (**46 Passed, 0 Failed**):
* **Auth & Password Reset Suite (`authForgotPassword.test.js`):** 10 passed, 0 failed
* **Backend & RAG Query Suite (`ragAndBackend.test.js`):** 13 passed, 0 failed
* **Scheme Database & Accuracy Suite (`schemeDatabase.test.js`):** 23 passed, 0 failed
  * Required-field (`schemeId`, `schemeName`, `category`) & enum validation
  * Schema defaults omit invented `Central`, `Active`, and `All India`
  * Missing / ambiguous jurisdiction stays `unknown`; missing state stays `[]`
  * Strict `computeDataCompleteness` check (both verification status and non-placeholder evidence required)
  * Separation of `targetGroupOrPurpose` vs `eligibilityCriteria` (`[]`)
  * Rejection of bare myScheme homepage as official `sourceUrl`
  * Curated `Verified` data preservation across metadata re-imports
  * Non-destructive dry-run of all 100 schemes
  * Ordinary `GET /api/schemes` default inclusion of `schemeStatus = unknown` records and honest unknown statuses
  * Live `/api/schemes` and `/api/schemes/:id` search, pagination (`page`/`limit`/`totalPages`), category/level/state filtering, ObjectId lookup, 404, and 503 resilience
