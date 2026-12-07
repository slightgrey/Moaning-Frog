// Firestore security rules tests. Run from this folder with: npm install && npm test
// (needs Java on PATH for the Firestore emulator; it never touches a real project).
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, test } from "node:test";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  collection, deleteDoc, doc, getCountFromServer, getDoc, getDocs, orderBy, query, serverTimestamp, setDoc, updateDoc,
} from "firebase/firestore";

let env;
const GROUP = "RBBT42"; // a normal group, made by bob
const PRIV = "PRVT42"; // a private group, made by bob

const score = (best, extra = {}) => ({ nickname: "Alice", best, level: 1, updatedAt: serverTimestamp(), ...extra });
const newGroup = (extra = {}) => ({ name: "Alice's group", createdBy: "alice", createdAt: serverTimestamp(), ...extra });
const join = (db, code, uid, nickname = "Alice") =>
  setDoc(doc(db, `groups/${code}/members/${uid}`), { joinedAt: serverTimestamp(), nickname });

// Same numbering as WeekId.kt: weeks start Monday 00:00 UTC.
const thisWeek = Math.floor((Math.floor(Date.now() / 86400000) + 3) / 7);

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
    const db = ctx.firestore();
    await setDoc(doc(db, `groups/${GROUP}`), { name: "Test group", createdBy: "bob", createdAt: new Date() });
    await setDoc(doc(db, `groups/${PRIV}`), { name: "Secret club", createdBy: "bob", createdAt: new Date(), private: true });
    await setDoc(doc(db, `groups/${PRIV}/members/bob`), { joinedAt: new Date(), nickname: "Bob" });
    await setDoc(doc(db, `groups/${PRIV}/scores/bob`), { nickname: "Bob", best: 50, level: 4, updatedAt: new Date() });
    await setDoc(doc(db, `groups/${PRIV}/weekly/${thisWeek}/scores/bob`), { nickname: "Bob", best: 50, level: 4, updatedAt: new Date() });
  });
});

const alice = () => env.authenticatedContext("alice").firestore();
const bob = () => env.authenticatedContext("bob").firestore();
const anon = () => env.unauthenticatedContext().firestore();

describe("scores", () => {
  test("a player can post a valid score for themselves", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12)));
  });

  test("a valid improvement is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12)));
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(20, { level: 3 })));
  });

  test("the same best with a new nickname is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12, { nickname: "Ally" })));
  });

  test("a player can't write another player's doc", async () => {
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}/scores/bob`), score(99)));
    await assertFails(setDoc(doc(alice(), "globalScores/bob"), score(99)));
  });

  test("a player can't lower their own best", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(30)));
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(5)));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(30)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(5)));
  });

  test("world scores can't be deleted", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(3)));
    await assertFails(deleteDoc(doc(alice(), "globalScores/alice")));
  });

  test("leaving a group: a player can take only their own entry off its boards", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(3)));
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/weekly/${thisWeek}/scores/alice`), score(3)));
    await assertFails(deleteDoc(doc(alice(), `groups/${PRIV}/scores/bob`)));
    await assertSucceeds(deleteDoc(doc(alice(), `groups/${GROUP}/scores/alice`)));
    await assertSucceeds(deleteDoc(doc(alice(), `groups/${GROUP}/weekly/${thisWeek}/scores/alice`)));
  });

  test("invalid data is rejected", async () => {
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(-1)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(50000)));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { nickname: "A" })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { updatedAt: new Date(0) })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { admin: true })));
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(3, { groupCode: GROUP })));
  });

  test("world scores never name a group (an empty code from older apps is fine)", async () => {
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { groupCode: GROUP })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(3, { groupCode: "" })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(4)));
  });

  test("a score can carry the player's skin", async () => {
    await assertSucceeds(setDoc(doc(alice(), `groups/${GROUP}/scores/alice`), score(12, { skin: "koi" })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12, { skin: "rainbow" })));
  });

  test("changing only the skin (same best) is accepted", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12, { skin: "classic" })));
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(12, { skin: "leaf" })));
  });

  test("a bad skin value is rejected", async () => {
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { skin: 7 })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { skin: "" })));
    await assertFails(setDoc(doc(alice(), "globalScores/alice"), score(3, { skin: "x".repeat(17) })));
  });

  test("scores can't be posted to a group that doesn't exist", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ZZZZZZ/scores/alice"), score(3)));
  });

  test("an unauthenticated user can't read or write", async () => {
    await assertFails(getDoc(doc(anon(), "globalScores/alice")));
    await assertFails(setDoc(doc(anon(), "globalScores/alice"), score(3)));
    await assertFails(getDoc(doc(anon(), `groups/${GROUP}`)));
    await assertFails(getDocs(collection(anon(), `groups/${GROUP}/scores`)));
  });

  test("signed-in players can read the world boards and a normal group's board", async () => {
    await assertSucceeds(setDoc(doc(alice(), "globalScores/alice"), score(3)));
    await assertSucceeds(getDoc(doc(bob(), "globalScores/alice")));
    await assertSucceeds(getDocs(query(collection(alice(), `groups/${GROUP}/scores`), orderBy("best", "desc"))));
  });
});

describe("groups", () => {
  test("a player can create a group with a valid code", async () => {
    await assertSucceeds(setDoc(doc(alice(), "groups/ABC234"), newGroup()));
  });

  test("a group can be created private", async () => {
    await assertSucceeds(setDoc(doc(alice(), "groups/ABC234"), newGroup({ private: true })));
    await assertFails(setDoc(doc(alice(), "groups/ABC235"), newGroup({ private: "yes" })));
  });

  test("codes with look-alike characters are rejected", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ABCO12"), newGroup({ name: "Crew" })));
  });

  test("a group needs a name of 2 to 40 characters", async () => {
    const make = (name) => setDoc(doc(alice(), "groups/ABC234"), newGroup({ name }));
    await assertFails(make(""));
    await assertFails(make("x"));
    await assertFails(make("x".repeat(41)));
    await assertFails(make(42));
    await assertSucceeds(make("Friday Karaoke Crew"));
  });

  test("a group can't be created on behalf of someone else", async () => {
    await assertFails(setDoc(doc(alice(), "groups/ABC234"), newGroup({ createdBy: "bob" })));
  });

  test("an existing group can't be overwritten or deleted", async () => {
    await assertFails(setDoc(doc(alice(), `groups/${GROUP}`), newGroup({ name: "mine now" })));
    await assertFails(deleteDoc(doc(bob(), `groups/${GROUP}`)));
  });

  test("a group can be fetched by its code, but nobody can list the groups", async () => {
    await assertSucceeds(getDoc(doc(alice(), `groups/${PRIV}`)));
    await assertFails(getDocs(collection(alice(), "groups")));
  });

  test("only the creator can make a group private or normal, and nothing else changes", async () => {
    await assertFails(updateDoc(doc(alice(), `groups/${GROUP}`), { private: true }));
    await assertSucceeds(updateDoc(doc(bob(), `groups/${GROUP}`), { private: true }));
    await assertSucceeds(updateDoc(doc(bob(), `groups/${GROUP}`), { private: false }));
    await assertFails(updateDoc(doc(bob(), `groups/${GROUP}`), { private: "no" }));
    await assertFails(updateDoc(doc(bob(), `groups/${GROUP}`), { name: "Renamed" }));
    await assertFails(updateDoc(doc(bob(), `groups/${GROUP}`), { private: true, createdBy: "alice" }));
  });
});

describe("members", () => {
  test("a player with the code can join, only as themselves", async () => {
    await assertSucceeds(join(alice(), PRIV, "alice"));
    await assertFails(join(alice(), PRIV, "carol"));
    await assertFails(join(alice(), "ZZZZZZ", "alice"));
  });

  test("a membership holds only the join time and a valid nickname", async () => {
    const m = (data) => setDoc(doc(alice(), `groups/${PRIV}/members/alice`), data);
    await assertFails(m({ joinedAt: new Date(0), nickname: "Alice" }));
    await assertFails(m({ joinedAt: serverTimestamp(), nickname: "Alice", admin: true }));
    await assertFails(m({ joinedAt: serverTimestamp(), nickname: "A" }));
    await assertFails(m({ joinedAt: serverTimestamp() }));
  });

  test("a member can change only their own nickname", async () => {
    await assertSucceeds(join(alice(), PRIV, "alice"));
    await assertSucceeds(updateDoc(doc(alice(), `groups/${PRIV}/members/alice`), { nickname: "Ally" }));
    await assertFails(updateDoc(doc(alice(), `groups/${PRIV}/members/alice`), { joinedAt: new Date(0) }));
    await assertFails(updateDoc(doc(alice(), `groups/${PRIV}/members/bob`), { nickname: "Bobby" }));
  });

  test("a private group's players are for members' eyes only", async () => {
    await assertFails(getDocs(collection(alice(), `groups/${PRIV}/members`)));
    await assertFails(getDoc(doc(alice(), `groups/${PRIV}/members/bob`)));
    await assertSucceeds(getDoc(doc(alice(), `groups/${PRIV}/members/alice`))); // am I in it? (not yet)
    await assertSucceeds(join(alice(), PRIV, "alice"));
    await assertSucceeds(getDocs(collection(alice(), `groups/${PRIV}/members`)));
  });

  test("a normal group's players are visible to anyone with the code", async () => {
    await assertSucceeds(join(bob(), GROUP, "bob", "Bob"));
    await assertSucceeds(getDocs(collection(alice(), `groups/${GROUP}/members`)));
  });

  test("players can leave, but not remove others", async () => {
    await assertSucceeds(join(alice(), PRIV, "alice"));
    await assertFails(deleteDoc(doc(alice(), `groups/${PRIV}/members/bob`)));
    await assertSucceeds(deleteDoc(doc(alice(), `groups/${PRIV}/members/alice`)));
  });
});

describe("private groups", () => {
  const board = (db, path) => query(collection(db, path), orderBy("best", "desc"));

  test("outsiders can't see a private group's boards", async () => {
    await assertFails(getDoc(doc(alice(), `groups/${PRIV}/scores/bob`)));
    await assertFails(getDocs(board(alice(), `groups/${PRIV}/scores`)));
    await assertFails(getCountFromServer(collection(alice(), `groups/${PRIV}/scores`)));
    await assertFails(getDocs(board(alice(), `groups/${PRIV}/weekly/${thisWeek}/scores`)));
  });

  test("outsiders can't post to a private group", async () => {
    await assertFails(setDoc(doc(alice(), `groups/${PRIV}/scores/alice`), score(3)));
    await assertFails(setDoc(doc(alice(), `groups/${PRIV}/weekly/${thisWeek}/scores/alice`), score(3)));
  });

  test("members can see and post", async () => {
    await assertSucceeds(getDocs(board(bob(), `groups/${PRIV}/scores`)));
    await assertSucceeds(join(alice(), PRIV, "alice"));
    await assertSucceeds(getDocs(board(alice(), `groups/${PRIV}/scores`)));
    await assertSucceeds(getCountFromServer(collection(alice(), `groups/${PRIV}/scores`)));
    await assertSucceeds(setDoc(doc(alice(), `groups/${PRIV}/scores/alice`), score(3)));
    await assertSucceeds(setDoc(doc(alice(), `groups/${PRIV}/weekly/${thisWeek}/scores/alice`), score(3)));
    await assertSucceeds(getDocs(board(alice(), `groups/${PRIV}/weekly/${thisWeek}/scores`)));
  });

  test("making a normal group private shuts outsiders out", async () => {
    await assertSucceeds(getDocs(board(alice(), `groups/${GROUP}/scores`)));
    await assertSucceeds(updateDoc(doc(bob(), `groups/${GROUP}`), { private: true }));
    await assertFails(getDocs(board(alice(), `groups/${GROUP}/scores`)));
    await assertSucceeds(join(alice(), GROUP, "alice"));
    await assertSucceeds(getDocs(board(alice(), `groups/${GROUP}/scores`)));
  });
});

describe("weekly scores", () => {
  const weekly = (week, uid = "alice") => `weeklyScores/${week}/scores/${uid}`;
  const groupWeekly = (week, uid = "alice") => `groups/${GROUP}/weekly/${week}/scores/${uid}`;

  test("a player can post this week's best to the world and to their group", async () => {
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), score(7, { skin: "leaf" })));
    await assertSucceeds(getDoc(doc(bob(), weekly(thisWeek))));
    await assertSucceeds(setDoc(doc(alice(), groupWeekly(thisWeek)), score(7)));
    await assertSucceeds(getDoc(doc(bob(), groupWeekly(thisWeek))));
  });

  test("past and future weeks are closed", async () => {
    for (const path of [weekly, groupWeekly]) {
      await assertFails(setDoc(doc(alice(), path(thisWeek - 1)), score(7)));
      await assertFails(setDoc(doc(alice(), path(thisWeek + 1)), score(7)));
      await assertFails(setDoc(doc(alice(), path("this-week")), score(7)));
    }
  });

  test("the weekly best can't go down and can't be posted for someone else", async () => {
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), score(20)));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), score(5)));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek, "bob")), score(99)));
    await assertSucceeds(setDoc(doc(alice(), groupWeekly(thisWeek)), score(20)));
    await assertFails(setDoc(doc(alice(), groupWeekly(thisWeek)), score(5)));
    await assertFails(setDoc(doc(alice(), groupWeekly(thisWeek, "bob")), score(99)));
    await assertFails(deleteDoc(doc(alice(), weekly(thisWeek))));
  });

  test("world weekly scores never name a group", async () => {
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), score(7, { groupCode: GROUP })));
    await assertSucceeds(setDoc(doc(alice(), weekly(thisWeek)), score(7, { groupCode: "" })));
    await assertFails(setDoc(doc(alice(), weekly(thisWeek)), score(7, { admin: true })));
  });
});
