#!/usr/bin/env node
/** Validate the project templates using the installed TapHound validators.
 * This is host-only schema validation; it does not start or finish a device case.
 */
import { readFile, mkdtemp, rm, access } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { pathToFileURL, fileURLToPath } from 'node:url';

const args = process.argv.slice(2);
if (args.length !== 2 || args[0] !== '--taphound-root') {
  console.error('Usage: node testing/live/taphound/validate.mjs --taphound-root /path/to/TapHound');
  process.exitCode = 2;
} else {
  let temporary;
  try {
    const project = fileURLToPath(new URL('../../../', import.meta.url));
    const folder = join(project, 'testing/live/taphound');
    const scripts = join(resolve(args[1]), 'field-skills/taphound-flash/scripts');
    const { validateOracleReview } = await import(pathToFileURL(join(scripts, 'oracle-review.mjs')).href);
    const { saveImpact } = await import(pathToFileURL(join(scripts, 'regression-gates.mjs')).href);
    const oracle = JSON.parse(await readFile(join(folder, 'oracle-review.json'), 'utf8'));
    validateOracleReview(oracle);
    const impact = JSON.parse(await readFile(join(folder, 'impact-plan.json'), 'utf8'));
    for (const symbol of impact.changedSymbols) {
      await access(join(project, symbol.file));
    }
    temporary = await mkdtemp(join(tmpdir(), 'vocalab-taphound-schema-'));
    const result = await saveImpact(temporary, join(folder, 'impact-plan.json'), { available: false });
    console.log(JSON.stringify({
      status: 'passed', scope: 'host-template-validation-only', deviceTested: false,
      oracleExpectations: oracle.expectations.length,
      requiredScenarios: result.requiredScenarios,
      requiredExistingTests: result.requiredTests,
    }, null, 2));
  } catch (error) {
    console.error(JSON.stringify({ status: 'failed', scope: 'host-template-validation-only', message: error.message }));
    process.exitCode = 1;
  } finally {
    if (temporary) await rm(temporary, { recursive: true, force: true });
  }
}
