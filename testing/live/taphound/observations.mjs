#!/usr/bin/env node
/** Draft and validate external observations. Never runs a device, gate or finish. */
import { readFile, writeFile, realpath, stat } from 'node:fs/promises';
import { createReadStream } from 'node:fs';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { resolve, join, relative, sep } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const folder = fileURLToPath(new URL('.', import.meta.url));
const json = async file => JSON.parse(await readFile(file, 'utf8'));
const fail = message => { throw new Error(message); };
async function digest(file) {
  const hash = createHash('sha256');
  for await (const part of createReadStream(file)) hash.update(part);
  return hash.digest('hex');
}
async function inside(root, file) {
  const actual = await realpath(file);
  const rel = relative(root, actual);
  if (!rel || rel === '..' || rel.startsWith(`..${sep}`) || rel.startsWith(sep)) fail('Evidence path escapes the selected Attempt.');
  if (!(await stat(actual)).isFile()) fail('Evidence must be a regular file.');
  return actual;
}
function argsOf(argv) {
  const [mode, ...rest] = argv;
  if (!['init', 'validate'].includes(mode)) fail('Usage: observations.mjs init|validate --feedback-dir DIR --attempt NNN [--scenario ID ...] [--taphound-root ROOT]');
  const args = { mode, scenario: [] };
  for (let i = 0; i < rest.length; i += 2) {
    const key = rest[i]?.replace(/^--/, '');
    if (!rest[i]?.startsWith('--') || !['feedback-dir', 'attempt', 'scenario', 'taphound-root'].includes(key) || !rest[i + 1] || rest[i + 1].startsWith('--')) fail('Unknown or incomplete option.');
    if (key === 'scenario') args.scenario.push(rest[i + 1]);
    else if (args[key]) fail(`Repeated --${key}.`);
    else args[key] = rest[i + 1];
  }
  if (!args['feedback-dir'] || !/^\d{3,}$/.test(args.attempt ?? '')) fail('An existing feedback directory and actual numeric Attempt ID are required.');
  if (mode === 'validate' && !args['taphound-root']) fail('validate requires --taphound-root to use native TapHound validators.');
  return args;
}

try {
  const args = argsOf(process.argv.slice(2));
  const feedback = await realpath(resolve(args['feedback-dir']));
  const manifest = await json(join(feedback, 'manifest.json'));
  if (manifest.final) fail('Finished case is immutable; create a new case instead.');
  const attemptRoot = await realpath(join(feedback, 'attempts', args.attempt));
  const attempt = await json(join(attemptRoot, 'attempt.json'));
  if (attempt.status !== 'passed') fail('The selected Attempt did not pass its actual execution; preserve the failure, do not turn it into PASS with observations.');
  const evidenceDir = await realpath(join(attemptRoot, 'evidence'));
  const nativePath = join(evidenceDir, 'scenario-results.json');
  const observedPath = join(evidenceDir, 'observed.json');
  const expected = await json(join(folder, 'scenario-results.template.json'));
  const observedTemplate = await json(join(folder, 'observed.template.json'));
  const known = new Map(expected.scenarios.map(s => [s.id, s]));
  const prefix = `attempts/${args.attempt}/evidence/`;

  if (args.mode === 'init') {
    if (!args.scenario.length || new Set(args.scenario).size !== args.scenario.length) fail('init needs one or more unique --scenario IDs actually assigned to this Attempt.');
    if (args.scenario.some(id => !known.has(id))) fail('Unknown scenario ID; use impact-plan.json.');
    for (const file of [nativePath, observedPath]) {
      try { await stat(file); fail('Observation files already exist; refusing to overwrite.'); }
      catch (error) { if (error.code !== 'ENOENT') throw error; }
    }
    const scenarios = args.scenario.map(id => structuredClone(known.get(id)));
    const ids = scenarios.flatMap(s => s.assertions.map(a => a.id));
    for (const scenario of scenarios) for (const assertion of scenario.assertions) assertion.evidence = prefix + 'observed.json';
    const observed = {
      measurements: Object.fromEntries(ids.map(id => [id, null])),
      provenance: Object.fromEntries(ids.map(id => [id, observedTemplate.provenance[id]])),
      note: observedTemplate.note,
    };
    await writeFile(observedPath, JSON.stringify(observed, null, 2) + '\n', { flag: 'wx', mode: 0o600 });
    await writeFile(nativePath, JSON.stringify({ version: 2, scenarios }, null, 2) + '\n', { flag: 'wx', mode: 0o600 });
    console.log(JSON.stringify({ status: 'draft-blocked', scenarios: args.scenario, actualMeasurements: 0,
      files: [nativePath, observedPath], nativeGateExecuted: false, performsDeviceActions: false }, null, 2));
  } else {
    const scripts = join(resolve(args['taphound-root']), 'field-skills/taphound-flash/scripts');
    const { verifyCustomScenarioReport, parseTestReport } = await import(pathToFileURL(join(scripts, 'regression-gates.mjs')).href);
    await inside(evidenceDir, nativePath);
    await inside(evidenceDir, observedPath);
    const report = await json(nativePath), observed = await json(observedPath);
    if (!Array.isArray(report.scenarios) || !report.scenarios.length) fail('No scenarios to validate.');
    const seen = new Set(), sources = new Set(), kinds = new Set();
    for (const scenario of report.scenarios) {
      if (seen.has(scenario.id) || !known.has(scenario.id)) fail('Duplicate or unknown scenario.');
      seen.add(scenario.id);
      const required = known.get(scenario.id).assertions;
      if (!Array.isArray(scenario.assertions) || JSON.stringify(scenario.assertions.map(a => a.id).sort()) !== JSON.stringify(required.map(a => a.id).sort())) fail(`Scenario ${scenario.id} is missing or changes a required assertion.`);
      for (const assertion of scenario.assertions) {
        const original = required.find(a => a.id === assertion.id);
        if (assertion.operator !== original.operator || assertion.expected !== original.expected || assertion.evidence !== prefix + 'observed.json') fail('Operator, expectation or same-Attempt observation binding changed.');
        const p = observed.provenance?.[assertion.id];
        const scope = observedTemplate.provenance[assertion.id].scope;
        const allowed = scope === 'unit' ? ['junit'] : ['human-attested', 'device-observation'];
        if (!p || p.scope !== scope || !allowed.includes(p.kind) || !p.observer?.trim() || !p.method?.trim() || !Number.isFinite(Date.parse(p.observedAt)) || !Array.isArray(p.sourceFiles) || !p.sourceFiles.length) fail(`Assertion ${assertion.id} lacks actual ${scope} provenance; unverified drafts are BLOCKED.`);
        kinds.add(p.kind);
        let junitMatched = false;
        for (const source of p.sourceFiles) {
          if (typeof source.path !== 'string' || !source.path.startsWith(prefix) || !/^[a-f0-9]{64}$/.test(source.sha256 ?? '')) fail('Each source needs a same-Attempt path and actual SHA-256.');
          const actual = await inside(evidenceDir, resolve(feedback, source.path));
          if ([nativePath, observedPath].includes(actual)) fail('Observation/result files cannot serve as their own raw evidence.');
          if (await digest(actual) !== source.sha256) fail('Raw evidence hash changed.');
          sources.add(source.path);
          if (p.kind === 'junit' && actual.endsWith('.xml')) {
            const text = await readFile(actual, 'utf8');
            const summary = parseTestReport(text, actual);
            const expectedClass = observedTemplate.provenance[assertion.id].testClass;
            const caseName = String(p.testCase ?? '').trim().replace(/\(\)$/, '');
            // Use the standard XML parser, not a whole-file name search: another
            // passing test must never hide a skipped/failed selected testcase.
            const cases = JSON.parse(execFileSync('python3', ['-c',
              'import json,sys,xml.etree.ElementTree as E\n' +
              'root=E.parse(sys.argv[1]).getroot()\n' +
              'print(json.dumps([{ "name":c.get("name",""), "class":c.get("classname",""), ' +
              '"notPassed":any(x.tag.rsplit("}",1)[-1] in ("skipped","failure","error") for x in c.iter() if x is not c) } ' +
              'for c in root.iter() if c.tag.rsplit("}",1)[-1]=="testcase"]))', actual],
              { encoding: 'utf8', maxBuffer: 4 * 1024 * 1024 }));
            const selected = cases.filter(c => c.class === expectedClass && c.name.replace(/\(\)$/, '') === caseName);
            const started = Date.parse(attempt.startedAt);
            if (!Number.isFinite(started)) fail('Attempt has no valid execution start timestamp for JUnit freshness.');
            const suiteStamp = text.match(/<testsuite\b[^>]*\btimestamp=["']([^"']+)["']/)?.[1];
            if ((await stat(actual)).mtimeMs < started - 1500 || (suiteStamp && /(?:Z|[+-]\d\d:?\d\d)$/.test(suiteStamp) && Date.parse(suiteStamp) < started - 1500)) fail('JUnit evidence predates the selected Attempt.');
            const expectedCase = observedTemplate.provenance[assertion.id].testCase;
            if (p.testClass !== expectedClass || caseName !== expectedCase || !caseName || selected.length !== 1 || selected[0].notPassed || summary.failures || summary.passed < 1) fail('JUnit does not prove the exact declared existing testcase passed; skipped, failed, wrong-class or duplicate cases are not evidence.');
            junitMatched = true;
          }
        }
        if (p.kind === 'junit' && !junitMatched) fail('Unit assertion needs a fresh matching JUnit testcase.');
      }
    }
    const attached = [{ path: prefix + 'scenario-results.json' }, { path: prefix + 'observed.json' }, ...[...sources].map(path => ({ path }))];
    const covered = verifyCustomScenarioReport(report, args.attempt, attached, { [prefix + 'observed.json']: observed });
    console.log(JSON.stringify({ status: 'ready-for-gate-review', scope: 'evidence-consistency-only', scenarios: covered,
      provenanceKinds: [...kinds], attachEvidence: attached.map(x => x.path), nativeGateExecuted: false,
      performsDeviceActions: false, warning: 'This validates provenance and native v2 consistency, not the truth of human observations or completion of all gates.' }, null, 2));
  }
} catch (error) {
  console.error(JSON.stringify({ status: 'blocked', scope: 'evidence-consistency-only', message: error.message,
    nativeGateExecuted: false, performsDeviceActions: false }));
  process.exitCode = 2;
}
