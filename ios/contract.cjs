const {initializeTestEnvironment, assertFails} = require("@firebase/rules-unit-testing");
const assert = require("node:assert/strict");
const fs = require("node:fs");

async function check() {
  assert.equal(process.env.FIRESTORE_EMULATOR_HOST, "127.0.0.1:8085");
  const env = await initializeTestEnvironment({
    projectId: "demo-vocalab",
    firestore: {host: "127.0.0.1", port: 8085, rules: fs.readFileSync("firestore.rules", "utf8")}
  });
  try {
    const {id, fields} = require("./fixture.json");
    fields.createdAt = new Date(fields.createdAt * 1000);
    const client = () => env.authenticatedContext("sim-A").firestore();
    const db = client();
    const path = "users/sim-A/practice_sessions";
    const doc = db.collection(path).doc(id);
    const write = () => db.runTransaction(async tx => {
      const old = await tx.get(doc);
      if (!old.exists) tx.set(doc, fields);
      else assert.equal(old.data().targetText, fields.targetText);
    });
    await write();
    await write();
    const result = await client().collection(path).orderBy("createdAt", "desc").get();
    assert.deepEqual(result.docs.map(row => row.id), [id]);
    assert.equal(result.docs[0].data().summaryFeedback, "【本地跟读 · 未评分】");
    await assertFails(doc.set(fields));
    await assertFails(env.authenticatedContext("sim-B").firestore().collection(path).get());
  } finally { await env.cleanup(); }
}
check().catch(error => { console.error(error); process.exitCode = 1; });
