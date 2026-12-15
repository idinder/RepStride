import { before, after, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, collection, getDoc, getDocs, setDoc, deleteDoc } from 'firebase/firestore';

// Do not allow this suite to run against a production project or nonlocal host.
const projectId = 'demo-repstride-rules';
if (process.env.FIRESTORE_EMULATOR_HOST !== '127.0.0.1:8080') {
  throw new Error('Start the isolated local emulator using npm run test:emulator.');
}
let env;
const live = {schemaVersion: 1, deleted: false, savedAt: 1796000000000, payloadJson: '{"synthetic":true}'};
const tomb = {schemaVersion: 1, deleted: true};
const db = uid => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();
const ref = (uid, owner = 'alice', id = 'sample-1') => doc(db(uid), 'users', owner, 'activities', id);
const list = (uid, owner) => collection(db(uid), 'users', owner, 'activities');
before(async () => {
  env = await initializeTestEnvironment({projectId, firestore: {host: '127.0.0.1', port: 8080, rules: readFileSync(new URL('./firestore.rules', import.meta.url), 'utf8')}});
});
beforeEach(async () => { await env.clearFirestore(); });
after(async () => { if (env) await env.cleanup(); });

test('R01 owner creates and reads own activity', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  assert.deepEqual((await assertSucceeds(getDoc(ref('alice')))).data(), live);
});
test('R02 owner lists own activities', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  assert.equal((await assertSucceeds(getDocs(list('alice', 'alice')))).size, 1);
});
test('R03 unauthenticated read and write denied', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertFails(getDoc(ref(null)));
  await assertFails(setDoc(ref(null, 'alice', 'new-1'), live));
});
test('R04 other account read denied', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertFails(getDoc(ref('bob')));
  await assertFails(getDocs(list('bob', 'alice')));
});
test('R05 other account write and tombstone denied', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertFails(setDoc(ref('bob', 'alice', 'new-1'), live));
  await assertFails(setDoc(ref('bob'), tomb));
});
test('R06 extra field denied', async () => {
  await assertFails(setDoc(ref('alice'), {...live, email: 'synthetic@example.invalid'}));
});
test('R07 invalid field type, timestamp or schema denied', async () => {
  for (const item of [{...live, savedAt: 'invalid'}, {...live, savedAt: 0}, {...live, schemaVersion: 2}, {...live, payloadJson: 42}]) {
    await assertFails(setDoc(ref('alice'), item));
  }
});
test('R08 oversized payload denied', async () => {
  await assertFails(setDoc(ref('alice'), {...live, payloadJson: 'x'.repeat(20001)}));
});
test('R09 repeated identical write allowed without duplicate', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertSucceeds(setDoc(ref('alice'), live));
  assert.equal((await assertSucceeds(getDocs(list('alice', 'alice')))).size, 1);
});
test('R10 changed immutable activity denied', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertFails(setDoc(ref('alice'), {...live, savedAt: live.savedAt + 1}));
});
test('R11 owner tombstone replaces live payload and prevents resurrection', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertSucceeds(setDoc(ref('alice'), tomb));
  assert.deepEqual((await assertSucceeds(getDoc(ref('alice')))).data(), tomb);
  await assertFails(setDoc(ref('alice'), live));
  await assertSucceeds(setDoc(ref('alice'), tomb));
});
test('R12 offline deletion marker may arrive before live document', async () => {
  await assertSucceeds(setDoc(ref('alice'), tomb));
  await assertFails(setDoc(ref('alice'), live));
});
test('R13 physical client deletion denied', async () => {
  await assertSucceeds(setDoc(ref('alice'), live));
  await assertFails(deleteDoc(ref('alice')));
  await assertSucceeds(setDoc(ref('alice'), tomb));
  await assertFails(deleteDoc(ref('alice')));
});
test('R14 malformed ID and unimplemented settings path denied', async () => {
  await assertFails(setDoc(ref('alice', 'alice', 'bad id'), live));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice', 'settings', 'weekly_goals'), {goal: 20}));
});

// Revision format uses a synthetic canonical payload, not any real account data.
const baseTrail = 'a'.repeat(64);
const revA = '11111111-1111-4111-8111-111111111111';
const revB = '22222222-2222-4222-8222-222222222222';
const run = (distance=420, trail=[]) => ({schemaVersion:1, deleted:false, savedAt:live.savedAt,
  payloadJson:JSON.stringify({id:'sample-1', timestamp:live.savedAt, type:'run', runType:'Easy run', distance, minutes:33, seconds:0, ...(trail.length?{revisionTrail:trail}:{})}),
  ...(trail.length?{revisionTrail:trail}:{})});
const workout = {...live,payloadJson:JSON.stringify({id:'sample-1',timestamp:live.savedAt,type:'workout',exercises:[]})};
test('R15 forward edit of canonical legacy run is allowed',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run()));
  const edited=run(450,[baseTrail,revA]); await assertSucceeds(setDoc(ref('alice'),edited));
  assert.deepEqual((await assertSucceeds(getDoc(ref('alice')))).data(),edited);
  await assertSucceeds(setDoc(ref('alice'),edited));
});
test('R16 multiple offline revisions upload as one forward change',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run()));
  await assertSucceeds(setDoc(ref('alice'),run(480,[baseTrail,revA,revB])));
  await assertFails(setDoc(ref('alice'),run(450,[baseTrail,revA])));
});
test('R17 competing branch and same-lineage changed payload denied',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run(450,[baseTrail,revA])));
  await assertFails(setDoc(ref('alice'),run(500,[baseTrail,revB])));
  await assertFails(setDoc(ref('alice'),run(480,[baseTrail,revA])));
  await assertFails(setDoc(ref('alice'),run(420)));
});
test('R18 deleted edited record cannot be resurrected',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run(450,[baseTrail,revA])));
  await assertSucceeds(setDoc(ref('alice'),tomb));
  await assertFails(setDoc(ref('alice'),run(480,[baseTrail,revA,revB])));
});
test('R19 other account cannot revise running data',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run()));
  await assertFails(setDoc(ref('bob'),run(450,[baseTrail,revA])));
});
test('R20 legacy strength record cannot be converted to a run revision',async()=>{
  await assertSucceeds(setDoc(ref('alice'),workout));
  await assertFails(setDoc(ref('alice'),run(450,[baseTrail,revA])));
});
test('R21 malformed trail rejected',async()=>{
  await assertFails(setDoc(ref('alice'),run(450,[baseTrail,revA,revA])));
  await assertFails(setDoc(ref('alice'),run(450,['bad',revA])));
  await assertFails(setDoc(ref('alice'),run(450,[baseTrail])));
});
test('R22 edited offline creation and repeated upload allowed',async()=>{
  const data=run(450,[baseTrail,revA]); await assertSucceeds(setDoc(ref('alice'),data));
  await assertSucceeds(setDoc(ref('alice'),data));
  assert.equal((await assertSucceeds(getDocs(list('alice','alice')))).size,1);
});

const strength = (reps=10, trail=[]) => ({schemaVersion:1, deleted:false, savedAt:live.savedAt,
  payloadJson:JSON.stringify({id:'sample-1',timestamp:live.savedAt,type:'workout',exercises:[{name:'Push-up',reps:[reps]}],...(trail.length?{revisionTrail:trail}:{})}),
  ...(trail.length?{revisionTrail:trail}:{})});
test('R23 forward strength edit permitted',async()=>{
  await assertSucceeds(setDoc(ref('alice'),strength()));
  await assertSucceeds(setDoc(ref('alice'),strength(12,[baseTrail,revA])));
  await assertSucceeds(setDoc(ref('alice'),strength(13,[baseTrail,revA,revB])));
  await assertFails(setDoc(ref('alice'),strength(12,[baseTrail,revA])));
});
test('R24 conflicting strength branches denied',async()=>{
  await assertSucceeds(setDoc(ref('alice'),strength(12,[baseTrail,revA])));
  await assertFails(setDoc(ref('alice'),strength(13,[baseTrail,revB])));
});
test('R25 cannot convert run to strength revision',async()=>{
  await assertSucceeds(setDoc(ref('alice'),run()));
  await assertFails(setDoc(ref('alice'),strength(12,[baseTrail,revA])));
});
test('R26 deleted strength cannot resurrect',async()=>{
  await assertSucceeds(setDoc(ref('alice'),strength()));
  await assertSucceeds(setDoc(ref('alice'),tomb));
  await assertFails(setDoc(ref('alice'),strength(12,[baseTrail,revA])));
});
test('R27 other account cannot edit strength',async()=>{
  await assertSucceeds(setDoc(ref('alice'),strength()));
  await assertFails(setDoc(ref('bob'),strength(12,[baseTrail,revA])));
});

const templateId='11111111-1111-4111-8111-111111111111';
const tr=(uid,owner='alice',id=templateId)=>doc(db(uid),'users',owner,'templates',id);
const plan=(revision=1)=>({schemaVersion:1,revision,deleted:false,payloadJson:'{"synthetic":true}'});
const planTomb=(revision)=>({schemaVersion:1,revision,deleted:true});
test('T01 owner create read list template',async()=>{await assertSucceeds(setDoc(tr('alice'),plan()));await assertSucceeds(getDoc(tr('alice')));await assertSucceeds(getDocs(collection(db('alice'),'users','alice','templates')));});
test('T02 isolate templates by owner',async()=>{await assertSucceeds(setDoc(tr('alice'),plan()));await assertFails(getDoc(tr('bob')));await assertFails(getDocs(collection(db('bob'),'users','alice','templates')));await assertFails(setDoc(tr('bob'),plan(2)));await assertFails(getDoc(tr(null)));});
test('T03 reject invalid template envelope',async()=>{for(const v of [plan(2),{...plan(),deleted:'false'},{...plan(),payloadJson:42},{...plan(),payloadJson:'x'.repeat(20001)},{...plan(),extra:true}])await assertFails(setDoc(tr('alice'),v));await assertFails(setDoc(tr('alice','alice','bad'),plan()));});
test('T04 forward revisions only',async()=>{await assertSucceeds(setDoc(tr('alice'),plan()));await assertSucceeds(setDoc(tr('alice'),plan()));await assertFails(setDoc(tr('alice'),{...plan(),payloadJson:'changed'}));await assertFails(setDoc(tr('alice'),plan(3)));await assertSucceeds(setDoc(tr('alice'),plan(2)));await assertFails(setDoc(tr('alice'),plan()));});
test('T05 permanent tombstone',async()=>{await assertSucceeds(setDoc(tr('alice'),plan()));await assertSucceeds(setDoc(tr('alice'),planTomb(2)));await assertSucceeds(setDoc(tr('alice'),planTomb(2)));await assertFails(setDoc(tr('alice'),plan(3)));await assertFails(deleteDoc(tr('alice')));});
test('T06 deletion before first upload allowed',async()=>{await assertSucceeds(setDoc(tr('alice'),planTomb(1)));await assertFails(setDoc(tr('alice'),plan(2)));});
