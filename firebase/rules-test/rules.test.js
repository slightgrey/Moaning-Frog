// Firestore security rules tests. Run from this folder with: npm install && npm test
// (needs Java on PATH for the Firestore emulator; it never touches a real project).
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, test } from "node:test";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, serverTimestamp, setDoc } from "firebase/firestore";

let env;
const GROUP = "RBBT42";

const score = (best, extra = {}) => ({ nickname: "Alice", best, level: 1, updatedAt: serverTimestamp(), ...extra });
const globalScore = (best, extra = {}) => score(best, { groupCode: GROUP, ...extra });

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-moaning-frog",
    firestore: { rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});

after(async () => env?.cleanup());

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), `groups/${GROUP}`), { name: "Test group", createdBy: "bob", createdAt: new Date() });
  });
});

const alice = () => env.authenticatedContext("alice").firestore();
const bob = () => env.authenticatedContext("bob").firestore();
const anon = () => env.unauthenticatedContext().firestore();

describe("scores", () => {
  test("a player can post a valid score for themselves", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12)));
  });

  test("a valid improvement is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12)));
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(20, { level: 3 })));
  });

  test("the same best with a new nickname is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12, { nickname: "Ally" })));
  });

  test("a player can't write another player's doc", async () => {
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}/scores/bob`), score(99)));
    await assertFails(setDoc(doc(alice(), "globalScores/bob"), globalScore(99)));
  });

  test("a player can't lower their own best", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(30)));
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(5)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(30)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(5)));
  });

  test("a player can't delete a score", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(3)));
    await assertFails(deleteDoc(doc(alice(), "globalScores/alice")));
  });

  test("invalid data is rejected", async () => {
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(-1)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(50000)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { nickname: "A" })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { updatedAt: new Date(0) })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { admin: true })));
  });

  test("a score can carry the player's skin", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12, { skin: "koi" })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12, { skin: "rainbow" })));
  });

  test("changing only the skin (same best) is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12, { skin: "classic" })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(12, { skin: "leaf" })));
  });

  test("a bad skin value is rejected", async () => {
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { skin: 7 })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { skin: "" })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), globalScore(3, { skin: "x".repeat(17) })));
  });

  test("scores can't be posted to a group that doesn't exist", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ZZZZZZ/scores/alice"), score(3)));
  });

  test("an unauthenticated user can't read or write", async () => {
    await assertFails(getDoc(doc(anon(), "globalScores/alice")));
    await assertFails(setDoc(doc(anon(), "globalScores/alice"), globalScore(3)));
    await assertFails(getDoc(doc(anon(), `groups/${GROUP}`)));
  });

  test("signed-in players can read the boards", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), globalScore(3)));
    await assertSucceeds(getDoc(doc(bob(), "globalScores/alice")));
  });
});

describe("groups", () => {
  test("a player can create a group with a valid code", async () => {
    await assertSucceeds(setDoc(doc(alice(), "groups/ABC234"), { name: "Alice's group", createdBy: "alice", createdAt: serverTimestamp() }));
  });

  test("codes with look-alike characters are rejected", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ABCO12"), { name: "Crew", createdBy: "alice", createdAt: serverTimestamp() }));
  });

  test("a group needs a name of 2 to 40 characters", async () => {
    const make = (name) => setDoc(doc(alice(), "groups/ABC234"), { name, createdBy: "alice", createdAt: serverTimestamp() });
    await assertFails(make(""));
    await assertFails(make("x"));
    await assertFails(make("x".repeat(41)));
    await assertFails(make(42));
    await assertSucceeds(make("Friday Karaoke Crew"));
  });

  test("a group can't be created on behalf of someone else", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ABC234"), { name: "Crew", createdBy: "bob", createdAt: serverTimestamp() }));
  });

  test("an existing group can't be overwritten or deleted", async () => {
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}`), { name: "mine now", createdBy: "alice", createdAt: serverTimestamp() }));
    await assertFails(deleteDoc(doc(bob(), `groups/${GROUP}`)));
  });
});

describe("weekly scores", () => {
  // Same numbering as WeekId.kt: weeks start Monday 00:00 UTC.
  const thisWeek = Math.floor((Math.floor(Date.now() / 86400000) + 3) / 7);
  const weekly = (week, uid = "alice") => `weeklyScores/${week}/scores/${uid}`;

  test("a player can post this week's best", async () => {
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), globalScore(7, { skin: "leaf" })));
    await assertSucceeds(getDoc(doc(bob(), weekly(thisWeek))));
  });

  test("past and future weeks are closed", async () => {
    await assertFails(setDoc(doc(alice(), weekly(thisWeek - 1)), globalScore(7)));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek + 1)), globalScore(7)));
    await assertFails(setDoc(doc(alice(), weekly("this-week")), globalScore(7)));
  });

  test("the weekly best can't go down and can't be posted for someone else", async () => {
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), globalScore(20)));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), globalScore(5)));
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), globalScore(20, { groupCode: "" })));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek, "bob")), globalScore(99)));
    await assertFails(deleteDoc(doc(alice(), weekly(thisWeek))));
  });

  test("weekly scores need a group code field and nothing extra", async () => {
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), score(7)));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), globalScore(7, { admin: true })));
  });
});
