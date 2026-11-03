const { spawn } = require('child_process');
const path = require('path');
const fs = require('fs');

function resolvePythonBinary() {
    if (process.env.PYTHON_BIN && fs.existsSync(process.env.PYTHON_BIN)) {
        return process.env.PYTHON_BIN;
    }

    const projectRoot = path.resolve(__dirname, '../../../../');
    const winVenv = path.join(projectRoot, 'RAG', 'venv', 'Scripts', 'python.exe');
    const linuxVenv = path.join(projectRoot, 'RAG', 'venv', 'bin', 'python');
    const nestedWinVenv = path.resolve(__dirname, '../../../RAG/venv/Scripts/python.exe');
    const nestedLinuxVenv = path.resolve(__dirname, '../../../RAG/venv/bin/python');

    if (fs.existsSync(winVenv)) return winVenv;
    if (fs.existsSync(linuxVenv)) return linuxVenv;
    if (fs.existsSync(nestedWinVenv)) return nestedWinVenv;
    if (fs.existsSync(nestedLinuxVenv)) return nestedLinuxVenv;

    if (process.env.LOCALAPPDATA) {
        const localPy = path.join(process.env.LOCALAPPDATA, 'Programs', 'Python', 'Python312', 'python.exe');
        if (fs.existsSync(localPy)) return localPy;
    }

    return process.platform === 'win32' ? 'python' : 'python3';
}

function resolveRagPaths() {
    let ragDir = path.resolve(__dirname, '../../../RAG');
    const nestedMetaPath = path.join(ragDir, 'semantic_index', 'scheme_metadata.json');
    if (!fs.existsSync(nestedMetaPath)) {
        const projectRoot = path.resolve(__dirname, '../../../../');
        const rootRagDir = path.join(projectRoot, 'RAG');
        if (
            fs.existsSync(path.join(rootRagDir, 'semantic_index', 'scheme_metadata.json')) ||
            fs.existsSync(path.join(rootRagDir, 'chroma_db', 'chroma.sqlite3'))
        ) {
            ragDir = rootRagDir;
        }
    }

    return {
        ragDir,
        scriptPath: path.join(ragDir, 'src', 'query_engine.py'),
        semanticIndexPath: path.join(ragDir, 'semantic_index', 'scheme_metadata.json'),
        dbPath: path.join(ragDir, 'chroma_db', 'chroma.sqlite3')
    };
}

/**
 * Optionally invokes the existing Python ONNX hybrid RAG retriever to surface
 * canonical candidate scheme IDs for free-text user requirements.
 * Never authoritative for eligibility, verification, or benefits; fails soft cleanly.
 */
function runPythonRagQuery({ query, k = 8, timeoutMs = 12000 }) {
    return new Promise((resolve) => {
        if (!query || typeof query !== 'string' || !query.trim()) {
            return resolve({ status: 'skipped', sources: [] });
        }

        const { ragDir, scriptPath, semanticIndexPath, dbPath } = resolveRagPaths();
        if (!fs.existsSync(scriptPath) || (!fs.existsSync(semanticIndexPath) && !fs.existsSync(dbPath))) {
            return resolve({ status: 'unavailable', sources: [] });
        }

        const pythonBin = resolvePythonBinary();
        let pyProcess;
        try {
            pyProcess = spawn(pythonBin, [scriptPath, '--stdin'], {
                cwd: ragDir,
                env: {
                    ...process.env,
                    PYTHONIOENCODING: 'utf-8',
                    FASTEMBED_CACHE_PATH: process.env.FASTEMBED_CACHE_PATH || path.join(ragDir, '.cache')
                }
            });
        } catch (_err) {
            return resolve({ status: 'unavailable', sources: [] });
        }

        let settled = false;
        let stdoutData = '';
        const timer = setTimeout(() => {
            if (settled) return;
            settled = true;
            try { pyProcess.kill(); } catch (_e) {}
            resolve({ status: 'timeout', sources: [] });
        }, timeoutMs);

        pyProcess.on('error', () => {
            if (settled) return;
            settled = true;
            clearTimeout(timer);
            resolve({ status: 'unavailable', sources: [] });
        });

        pyProcess.stdout.on('data', (chunk) => {
            stdoutData += chunk.toString('utf-8');
        });

        pyProcess.on('close', (code) => {
            if (settled) return;
            settled = true;
            clearTimeout(timer);

            if (code !== 0) {
                return resolve({ status: 'unavailable', sources: [] });
            }

            try {
                const parsed = JSON.parse(stdoutData.trim());
                const sources = Array.isArray(parsed.sources) ? parsed.sources : [];
                return resolve({
                    status: sources.length > 0 ? 'applied' : 'no_context',
                    sources: sources
                        .filter(s => s && typeof s.schemeId === 'string' && s.schemeId.trim().length > 0)
                        .map(s => ({
                            schemeId: s.schemeId.trim().toUpperCase(),
                            score: typeof s.score === 'number' ? s.score : null,
                            similarity: typeof s.similarity === 'number' ? s.similarity : null
                        }))
                });
            } catch (_e) {
                return resolve({ status: 'unavailable', sources: [] });
            }
        });

        try {
            pyProcess.stdin.write(JSON.stringify({ query: query.trim(), k, mode: 'hybrid' }));
            pyProcess.stdin.end();
        } catch (_err) {
            if (!settled) {
                settled = true;
                clearTimeout(timer);
                resolve({ status: 'unavailable', sources: [] });
            }
        }
    });
}

/**
 * Produces a canonical schemeId -> hint map using RAG retrieval (or injected test runner).
 */
async function retrieveRagCandidateHints({ query, enabled = true, k = 8, ragRunner = runPythonRagQuery }) {
    if (!enabled || !query || !query.trim()) {
        return { ragStatus: 'skipped', hintsById: new Map() };
    }

    const result = await ragRunner({ query, k });
    const hintsById = new Map();
    if (Array.isArray(result.sources)) {
        for (const item of result.sources) {
            if (!item || !item.schemeId) continue;
            const id = item.schemeId.trim().toUpperCase();
            if (!hintsById.has(id)) {
                hintsById.set(id, item);
            }
        }
    }

    return {
        ragStatus: result.status || 'unavailable',
        hintsById
    };
}

module.exports = {
    runPythonRagQuery,
    retrieveRagCandidateHints
};
