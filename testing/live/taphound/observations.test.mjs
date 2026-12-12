/** Synthetic host fixtures only. These tests never connect to Android. */
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, mkdir, writeFile, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';

const nativeRoot = process.env.TAPHOUND_TEST_ROOT;
const script = fileURLToPath(new URL('observations.mjs', import.meta.url));
const options = { skip: !nativeRoot };
const json = async path => JSON.parse(await readFile(path, 'utf8'));
const put = (path, data) => writeFile(path, JSON.stringify(data));
async function fixture(t, scenario = 'fallback-double-failure') {
  const root = await mkdtemp(join(tmpdir(), 'vocalab-observation-host-test-'));
  t.after(() => rm(root, { recursive: true, force: true }));
  const evidence = join(root, 'attempts/001/evidence');
  await mkdir(evidence, { recursive: true });
  const now = new Date().toISOString();
  await put(join(root, 'manifest.json'), { schemaVersion: 1, syntheticFixture: true });
  await put(join(root, 'attempts/001/attempt.json'), { status: 'passed', startedAt: now, syntheticFixture: true });
  const call = (mode, ...args) => spawnSync(process.execPath, [script, mode, '--feedback-dir', root,
    '--attempt', '001', ...(mode === 'validate' ? ['--taphound-root', nativeRoot] : []), ...args],
    { encoding: 'utf8', timeout: 20000 });
  const draft = call('init', '--scenario', scenario);
  assert.equal(draft.status, 0, draft.stderr);
  return { root, evidence, now, call,
    report: await json(join(evidence, 'scenario-results.json')),
    observed: await json(join(evidence, 'observed.json')) };
}
async function setSource(f, text, extension = 'xml') {
  const name = `synthetic-fixture.${extension}`;
  await writeFile(join(f.evidence, name), text);
  for (const p of Object.values(f.observed.provenance)) {
    p.sourceFiles = [{ path: `attempts/001/evidence/${name}`,
      sha256: createHash('sha256').update(text).digest('hex') }];
  }
  await put(join(f.evidence, 'observed.json'), f.observed);
}
async function fill(f, kind = 'junit') {
  for (const scenario of f.report.scenarios) {
    scenario.status = 'passed';
    for (const a of scenario.assertions) {
      a.actual = true;
      f.observed.measurements[a.id] = true;
      Object.assign(f.observed.provenance[a.id], { kind, observer: 'SYNTHETIC_HOST_FIXTURE',
        observedAt: f.now, method: 'Synthetic evidence-format fixture, not a device observation' });
    }
  }
  await put(join(f.evidence, 'scenario-results.json'), f.report);
  await put(join(f.evidence, 'observed.json'), f.observed);
}
function xml(f, targetBody = '', targetClass) {
  const p = Object.values(f.observed.provenance)[0];
  return `<testsuite name="${p.testClass}" tests="2" failures="0" errors="0" skipped="${targetBody.includes('skipped') ? 1 : 0}" timestamp="${f.now}">` +
    `<testcase classname="${targetClass ?? p.testClass}" name="${p.testCase}">${targetBody}</testcase>` +
    `<testcase classname="${p.testClass}" name="unrelated passing fixture" /></testsuite>`;
}

test('draft is blocked, null measurements remain unknown and files cannot be overwritten', options, async t => {
  const f = await fixture(t);
  assert.equal(f.report.scenarios[0].status, 'blocked');
  assert.ok(Object.values(f.observed.measurements).every(v => v === null));
  assert.equal(f.call('validate').status, 2);
  assert.equal(f.call('init', '--scenario', 'fallback-double-failure').status, 2);
});
test('valid synthetic JUnit is consistency-only and never executes gates or a device', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f));
  const result = f.call('validate');
  assert.equal(result.status, 0, result.stderr);
  const out = JSON.parse(result.stdout);
  assert.equal(out.status, 'ready-for-gate-review');
  assert.equal(out.scope, 'evidence-consistency-only');
  assert.equal(out.nativeGateExecuted, false);
  assert.equal(out.performsDeviceActions, false);
});
test('operator mutation is refused even when actual equals expected', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f));
  f.report.scenarios[0].assertions[0].operator = 'notEquals';
  await put(join(f.evidence, 'scenario-results.json'), f.report);
  const result = f.call('validate');
  assert.equal(result.status, 2);
  assert.match(result.stderr, /Operator/);
});
test('selected skipped testcase is refused despite another testcase passing', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f, '<skipped message="fixture" />'));
  const result = f.call('validate');
  assert.equal(result.status, 2);
  assert.match(result.stderr, /exact declared existing testcase/);
});
test('selected failed testcase is refused even when suite counts are misleading', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f, '<failure message="fixture" />'));
  assert.equal(f.call('validate').status, 2);
});
test('selected testcase must itself have the expected classname', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f, '', 'example.UnrelatedTest'));
  assert.equal(f.call('validate').status, 2);
});
test('human provenance stays human-attested, never promoted to a device measurement', options, async t => {
  const f = await fixture(t, 'leave-releases-mic');
  await fill(f, 'human-attested'); await setSource(f, 'SYNTHETIC HOST FIXTURE ONLY', 'md');
  const result = f.call('validate');
  assert.equal(result.status, 0, result.stderr);
  assert.deepEqual(JSON.parse(result.stdout).provenanceKinds, ['human-attested']);
});
test('tampered raw evidence fails its stored hash', options, async t => {
  const f = await fixture(t);
  await fill(f); await setSource(f, xml(f));
  await writeFile(join(f.evidence, 'synthetic-fixture.xml'), 'tampered');
  assert.equal(f.call('validate').status, 2);
});
test('finished cases cannot receive or revalidate mutable observations', options, async t => {
  const f = await fixture(t);
  await put(join(f.root, 'manifest.json'), { schemaVersion: 1, final: { status: 'BLOCKED' } });
  assert.equal(f.call('validate').status, 2);
  assert.equal(f.call('init', '--scenario', 'route-guard').status, 2);
});
