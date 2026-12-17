// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot Claude Sonnet 5.5
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, test } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  arrayRemove,
  arrayUnion,
  collection,
  deleteDoc,
  deleteField,
  doc,
  FieldPath,
  getDoc,
  getDocs,
  limit,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
} from "firebase/firestore";

const ALICE = "alice-uid";
const BOB = "bob-uid";
const EVE = "eve-uid";

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-polybazaar",
    firestore: { rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});

after(() => env.cleanup());

beforeEach(() => env.clearFirestore());

const signedIn = (uid, email, emailVerified) =>
  env.authenticatedContext(uid, { email, email_verified: emailVerified }).firestore();
const verified = (uid) => signedIn(uid, `${uid}@epfl.ch`, true);
const unverified = (uid) => signedIn(uid, `${uid}@epfl.ch`, false);
/** A verified account whose address is not at EPFL, made through the Firebase Auth API. */
const outsider = (uid) => signedIn(uid, `${uid}@gmail.com`, true);
const signedOut = () => env.unauthenticatedContext().firestore();

/** Writes documents with the rules turned off, to set up a test. */
async function seed(path, data) {
  await env.withSecurityRulesDisabled((context) => setDoc(doc(context.firestore(), path), data));
}

/** Seeds a user as sign-up leaves it: a username entry and a profile document. */
async function seedUser(uid, username) {
  await seed(`usernames/${username}`, { uid });
  await seed(`users/${uid}`, { username });
}

/** Seeds [blocker]'s block of [blocked] (#642), as if made earlier. */
async function block(blocker, blocked) {
  await seed(`users/${blocker}/blocked/${blocked}`, { blockedAt: new Date(0) });
}

/** Commits what sign-up writes: the username entry and the profile, in one batch. */
function signUp(db, uid, username, usernameData = { uid }) {
  const batch = writeBatch(db);
  batch.set(doc(db, `usernames/${username}`), usernameData);
  batch.set(doc(db, `users/${uid}`), { username }, { merge: true });
  return batch.commit();
}

function itemListing(overrides = {}) {
  return {
    ownerUid: ALICE,
    category: "item_tools",
    price: 12.5,
    type: "ITEM",
    title: "Drill",
    description: "Cordless drill",
    imagePaths: [],
    paused: false,
    refundValue: 100,
    ...overrides,
  };
}

function serviceListing(overrides = {}) {
  const { refundValue, ...service } = itemListing({
    type: "SERVICE",
    category: "service_tutoring",
  });
  return { ...service, ...overrides };
}

/**
 * The photo every new listing needs (#675), as the first image of listing [id]. The listings above
 * have none, like a listing saved before that: the tests that create one give it this photo.
 */
const photo = (id, owner = ALICE) => [`listings/${owner}/${id}/images/0`];

describe("usernames", () => {
  test("anyone can check whether a username is taken", async () => {
    await seedUser(ALICE, "alice");
    await assertSucceeds(getDoc(doc(signedOut(), "usernames/alice")));
  });

  test("a user can look up their own username by uid", async () => {
    await seedUser(ALICE, "alice");
    const db = unverified(ALICE);
    await assertSucceeds(
      getDocs(query(collection(db, "usernames"), where("uid", "==", ALICE), limit(1))),
    );
  });

  test("a user cannot look up another user's username by uid", async () => {
    await seedUser(BOB, "bob");
    const db = verified(ALICE);
    await assertFails(getDocs(query(collection(db, "usernames"), where("uid", "==", BOB))));
  });

  test("a user can claim a username for themselves at sign-up", async () => {
    await assertSucceeds(signUp(unverified(ALICE), ALICE, "alice"));
  });

  test("a username cannot be claimed without the profile that names it", async () => {
    await assertFails(setDoc(doc(unverified(ALICE), "usernames/alice"), { uid: ALICE }));
  });

  test("a username cannot be claimed with a profile that names another one", async () => {
    const db = unverified(ALICE);
    const batch = writeBatch(db);
    batch.set(doc(db, "usernames/alice"), { uid: ALICE });
    batch.set(doc(db, "usernames/alice2"), { uid: ALICE });
    batch.set(doc(db, `users/${ALICE}`), { username: "alice" });
    await assertFails(batch.commit());
  });

  test("an account cannot claim a second username", async () => {
    const db = unverified(ALICE);
    await assertSucceeds(signUp(db, ALICE, "alice"));
    await assertFails(setDoc(doc(db, "usernames/alice2"), { uid: ALICE }));
    await assertFails(signUp(db, ALICE, "alice2"));
  });

  test("a user cannot claim a username for someone else", async () => {
    await assertFails(signUp(verified(ALICE), ALICE, "alice", { uid: BOB }));
  });

  test("a signed-out user cannot claim a username", async () => {
    await assertFails(setDoc(doc(signedOut(), "usernames/alice"), { uid: ALICE }));
  });

  test("only an EPFL address can claim a username", async () => {
    await assertFails(signUp(outsider(ALICE), ALICE, "alice"));
    await assertFails(signUp(signedIn(ALICE, "alice@notepfl.ch", true), ALICE, "alice"));
    await assertFails(signUp(signedIn(ALICE, "alice@epfl.ch.evil.com", true), ALICE, "alice"));
    await assertSucceeds(signUp(signedIn(ALICE, "Alice@EPFL.CH", false), ALICE, "alice"));
  });

  test("a username entry holds only the uid", async () => {
    await assertFails(signUp(verified(ALICE), ALICE, "alice", { uid: ALICE, email: "a@epfl.ch" }));
  });

  test("a username must be lowercase and trimmed", async () => {
    await assertFails(signUp(verified(ALICE), ALICE, "Alice"));
    await assertFails(signUp(verified(ALICE), ALICE, " alice"));
  });

  test("a username cannot be changed or released", async () => {
    await seedUser(ALICE, "alice");
    const db = verified(ALICE);
    await assertFails(setDoc(doc(db, "usernames/alice"), { uid: ALICE }));
    await assertFails(deleteDoc(doc(db, "usernames/alice")));
  });
});

describe("users", () => {
  test("sign-up writes the username and profile in one batch before verification", async () => {
    await assertSucceeds(signUp(unverified(ALICE), ALICE, "alice"));
  });

  test("a non-EPFL account cannot sign up", async () => {
    await assertFails(signUp(outsider(ALICE), ALICE, "alice"));
  });

  test("a profile needs a username owned by the same user", async () => {
    await seedUser(BOB, "bob");
    await assertFails(setDoc(doc(verified(ALICE), `users/${ALICE}`), { username: "bob" }));
    await assertFails(setDoc(doc(verified(ALICE), `users/${ALICE}`), { username: "nobody" }));
  });

  test("a user cannot create another user's profile", async () => {
    await seed("usernames/bob", { uid: BOB });
    await assertFails(setDoc(doc(verified(ALICE), `users/${BOB}`), { username: "bob" }));
  });

  test("sign-in can rewrite the username of an existing profile before verifying", async () => {
    await seedUser(ALICE, "alice");
    await assertSucceeds(
      setDoc(doc(unverified(ALICE), `users/${ALICE}`), { username: "alice" }, { merge: true }),
    );
  });

  test("an unverified user cannot edit their profile", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(unverified(ALICE), `users/${ALICE}`);
    await assertFails(updateDoc(profile, { bio: "Hi" }));
    await assertFails(updateDoc(profile, { photoPath: `users/${ALICE}/profile.jpg` }));
  });

  test("a non-EPFL account cannot edit a profile", async () => {
    await seedUser(ALICE, "alice");
    await assertFails(updateDoc(doc(outsider(ALICE), `users/${ALICE}`), { bio: "Hi" }));
  });

  test("a user can edit their bio and photo", async () => {
    await seedUser(ALICE, "alice");
    await assertSucceeds(
      setDoc(
        doc(verified(ALICE), `users/${ALICE}`),
        { bio: "Hi", photoPath: `users/${ALICE}/profile.jpg` },
        { merge: true },
      ),
    );
  });

  test("a profile photo is the user's own Storage path, not a URL", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(verified(ALICE), `users/${ALICE}`);
    await assertFails(updateDoc(profile, { photoPath: `users/${BOB}/profile.jpg` }));
    await assertFails(
      updateDoc(profile, { photoPath: "https://firebasestorage.googleapis.com/v0/b/x/o/p?token=t" }),
    );
    // The old field held a download URL, which works for anyone who has it.
    await assertFails(updateDoc(profile, { photoUrl: "https://example.com/p.jpg" }));
  });

  test("a user can save and remove their USDC wallet (#558)", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(verified(ALICE), `users/${ALICE}`);
    await assertSucceeds(updateDoc(profile, { walletAddress: "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7" }));
    await assertSucceeds(updateDoc(profile, { walletAddress: deleteField() }));
  });

  test("a wallet is an EVM address, and only its owner sets it", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(verified(ALICE), `users/${ALICE}`);
    for (const walletAddress of ["0x123", "B4Fa236625AbF3b98DFe087963593827D16Ec7E7", `0x${"g".repeat(40)}`, 42]) {
      await assertFails(updateDoc(profile, { walletAddress }));
    }
    await seedUser(BOB, "bob");
    await assertFails(updateDoc(doc(verified(ALICE), `users/${BOB}`), { walletAddress: `0x${"1".repeat(40)}` }));
    await assertFails(updateDoc(doc(unverified(ALICE), `users/${ALICE}`), { walletAddress: `0x${"1".repeat(40)}` }));
  });

  test("a user can look for their funded bookings before changing wallet", async () => {
    // FirebaseWalletRepository.hasFundedBooking runs this query, as renter then as lender.
    const db = verified(ALICE);
    for (const party of ["renterUid", "lenderUid"]) {
      await assertSucceeds(
        getDocs(query(collection(db, "bookings"), where(party, "==", ALICE), where("payment.state", "==", "FUNDED"), limit(1))),
      );
      await assertFails(
        getDocs(query(collection(db, "bookings"), where(party, "==", BOB), where("payment.state", "==", "FUNDED"), limit(1))),
      );
    }
  });

  test("a user can look for their accepted USDC bookings before changing wallet", async () => {
    // FirebaseWalletRepository.awaitsDeposit runs this query, as renter then as lender.
    const db = verified(ALICE);
    const accepted = (party, uid) =>
      query(collection(db, "bookings"), where(party, "==", uid), where("paymentMethod", "==", "USDC"), where("status", "==", "CONFIRMED"));
    for (const party of ["renterUid", "lenderUid"]) {
      await assertSucceeds(getDocs(accepted(party, ALICE)));
      await assertFails(getDocs(accepted(party, BOB)));
    }
  });

  test("a bio is text", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(verified(ALICE), `users/${ALICE}`);
    await assertSucceeds(updateDoc(profile, { bio: "Weekend maker" }));
    await assertFails(updateDoc(profile, { bio: 42 }));
  });

  test("a bio can have at most 500 characters", async () => {
    await seedUser(ALICE, "alice");
    const profile = doc(verified(ALICE), `users/${ALICE}`);
    await assertSucceeds(updateDoc(profile, { bio: "a".repeat(500) }));
    await assertFails(updateDoc(profile, { bio: "a".repeat(501) }));
  });

  test("a username has 3 to 30 characters", async () => {
    await assertSucceeds(signUp(unverified(ALICE), ALICE, "abc"));
    await assertSucceeds(signUp(unverified(BOB), BOB, "b".repeat(30)));
    await assertFails(signUp(unverified("carol-uid"), "carol-uid", "ab"));
    await assertFails(signUp(unverified("dave-uid"), "dave-uid", "d".repeat(31)));
  });

  test("a user cannot change their username", async () => {
    await seedUser(ALICE, "alice");
    await seed("usernames/alicia", { uid: ALICE });
    await assertFails(updateDoc(doc(verified(ALICE), `users/${ALICE}`), { username: "alicia" }));
  });

  test("a profile cannot hold unknown fields", async () => {
    await seedUser(ALICE, "alice");
    await assertFails(updateDoc(doc(verified(ALICE), `users/${ALICE}`), { isAdmin: true }));
  });

  test("a user cannot edit another user's profile", async () => {
    await seedUser(BOB, "bob");
    await assertFails(updateDoc(doc(verified(ALICE), `users/${BOB}`), { bio: "hacked" }));
  });

  test("a profile cannot be deleted", async () => {
    await seedUser(ALICE, "alice");
    await assertFails(deleteDoc(doc(verified(ALICE), `users/${ALICE}`)));
  });

  test("a verified user can read any profile", async () => {
    await seedUser(BOB, "bob");
    await assertSucceeds(getDoc(doc(verified(ALICE), `users/${BOB}`)));
  });

  test("an unverified user can read only their own profile", async () => {
    await seedUser(ALICE, "alice");
    await seedUser(BOB, "bob");
    await assertSucceeds(getDoc(doc(unverified(ALICE), `users/${ALICE}`)));
    await assertFails(getDoc(doc(unverified(ALICE), `users/${BOB}`)));
  });

  test("a signed-out user or non-EPFL account cannot read others' profiles", async () => {
    await seedUser(ALICE, "alice");
    await assertFails(getDoc(doc(signedOut(), `users/${ALICE}`)));
    await assertFails(getDoc(doc(outsider(BOB), `users/${ALICE}`)));
  });
});

describe("devices", () => {
  const device = (db, uid = ALICE) => doc(db, `users/${uid}/devices/fid-1`);
  const stamp = () => ({ updatedAt: serverTimestamp() });

  test("a verified user can store and refresh their device", async () => {
    await assertSucceeds(setDoc(device(verified(ALICE)), stamp()));
    await assertSucceeds(setDoc(device(verified(ALICE)), stamp()));
  });

  test("an unverified or non-EPFL account cannot store a device", async () => {
    await assertFails(setDoc(device(unverified(ALICE)), stamp()));
    await assertFails(setDoc(device(outsider(ALICE)), stamp()));
  });

  test("a user cannot store a device for someone else", async () => {
    await assertFails(setDoc(device(verified(BOB)), stamp()));
  });

  test("a device holds only the server time it was stored at", async () => {
    await assertFails(setDoc(device(verified(ALICE)), { ...stamp(), platform: "android" }));
    await assertFails(setDoc(device(verified(ALICE)), { updatedAt: new Date() }));
    await assertFails(setDoc(device(verified(ALICE)), {}));
  });

  test("a user can remove their own device, verified or not", async () => {
    await seed(`users/${ALICE}/devices/fid-1`, { updatedAt: new Date() });
    await assertSucceeds(deleteDoc(device(verified(ALICE))));
    await seed(`users/${ALICE}/devices/fid-1`, { updatedAt: new Date() });
    await assertSucceeds(deleteDoc(device(unverified(ALICE))));
  });

  test("a user cannot remove someone else's device", async () => {
    await seed(`users/${ALICE}/devices/fid-1`, { updatedAt: new Date() });
    await assertFails(deleteDoc(device(verified(BOB))));
  });

  test("nobody can read the devices, their owner included", async () => {
    await seed(`users/${ALICE}/devices/fid-1`, { updatedAt: new Date() });
    await assertFails(getDoc(device(verified(ALICE))));
    await assertFails(getDocs(collection(verified(ALICE), `users/${ALICE}/devices`)));
    await assertFails(getDoc(device(verified(BOB))));
  });
});

describe("blocked users", () => {
  const blockDoc = (db, uid = ALICE, blocked = BOB) => doc(db, `users/${uid}/blocked/${blocked}`);
  const stamp = () => ({ blockedAt: serverTimestamp() });

  beforeEach(async () => {
    await seedUser(ALICE, "alice");
    await seedUser(BOB, "bob");
  });

  test("a verified user can block another user", async () => {
    await assertSucceeds(setDoc(blockDoc(verified(ALICE)), stamp()));
  });

  test("an unverified or non-EPFL account cannot block", async () => {
    await assertFails(setDoc(blockDoc(unverified(ALICE)), stamp()));
    await assertFails(setDoc(blockDoc(outsider(ALICE)), stamp()));
  });

  test("a user cannot block on someone else's behalf", async () => {
    await assertFails(setDoc(blockDoc(verified(EVE)), stamp()));
    await assertFails(setDoc(blockDoc(verified(BOB), ALICE, BOB), stamp()));
  });

  test("a user cannot block themselves or a user who doesn't exist", async () => {
    await assertFails(setDoc(blockDoc(verified(ALICE), ALICE, ALICE), stamp()));
    await assertFails(setDoc(blockDoc(verified(ALICE), ALICE, EVE), stamp()));
  });

  test("a block holds only the server time it was made at", async () => {
    await assertFails(setDoc(blockDoc(verified(ALICE)), { ...stamp(), reason: "spam" }));
    await assertFails(setDoc(blockDoc(verified(ALICE)), { blockedAt: new Date() }));
    await assertFails(setDoc(blockDoc(verified(ALICE)), {}));
  });

  test("blocking again only re-stamps the time", async () => {
    await block(ALICE, BOB);
    await assertSucceeds(setDoc(blockDoc(verified(ALICE)), stamp()));
    await assertFails(setDoc(blockDoc(verified(ALICE)), { ...stamp(), reason: "spam" }));
    await assertFails(setDoc(blockDoc(verified(ALICE)), { blockedAt: new Date() }));
    await assertFails(setDoc(blockDoc(unverified(ALICE)), stamp()));
    await assertFails(setDoc(blockDoc(verified(BOB), ALICE, BOB), stamp()));
  });

  test("a user can unblock, verified or not, but not for someone else", async () => {
    await block(ALICE, BOB);
    await assertFails(deleteDoc(blockDoc(verified(BOB))));
    await assertFails(deleteDoc(blockDoc(verified(EVE))));
    await assertSucceeds(deleteDoc(blockDoc(unverified(ALICE))));
    await block(ALICE, BOB);
    await assertSucceeds(deleteDoc(blockDoc(verified(ALICE))));
  });

  test("only the blocker can see their blocks", async () => {
    await block(ALICE, BOB);
    await assertSucceeds(getDoc(blockDoc(verified(ALICE))));
    await assertSucceeds(getDocs(collection(verified(ALICE), `users/${ALICE}/blocked`)));
    // The blocked user can't find out, and nobody else can either.
    await assertFails(getDoc(blockDoc(verified(BOB))));
    await assertFails(getDocs(collection(verified(BOB), `users/${ALICE}/blocked`)));
    await assertFails(getDoc(blockDoc(verified(EVE))));
  });
});

describe("listings", () => {
  test("title, description, price and refund value stay within the app's limits", async () => {
    const create = (id, data) =>
      setDoc(doc(verified(ALICE), `listings/${id}`), { ...data, imagePaths: photo(id) });
    await assertSucceeds(
      create(
        "max",
        itemListing({
          title: "t".repeat(80),
          description: "d".repeat(1000),
          price: 10000,
          refundValue: 100000,
        }),
      ),
    );
    await assertFails(create("title", itemListing({ title: "t".repeat(81) })));
    await assertFails(create("desc", itemListing({ description: "d".repeat(1001) })));
    await assertFails(create("price", itemListing({ price: 10000.01 })));
    await assertFails(create("refund", itemListing({ refundValue: 100000.01 })));
    await assertFails(create("service", serviceListing({ price: 10001 })));
  });

  test("an update cannot exceed the limits either", async () => {
    await seed("listings/l1", itemListing());
    const listing = doc(verified(ALICE), "listings/l1");
    await assertFails(setDoc(listing, itemListing({ title: "t".repeat(81) })));
    await assertSucceeds(setDoc(listing, itemListing({ title: "t".repeat(80) })));
  });

  test("a verified user can create an item listing", async () => {
    await assertSucceeds(setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1") })));
  });

  describe("bookings", () => {
    // First booked day, 30 days from now, so these tests never book a day in the past.
    const day0 = Math.floor(Date.now() / 86_400_000) + 30;
    const booking = (overrides = {}) => ({
      listingId: "l1",
      renterUid: BOB,
      lenderUid: ALICE,
      days: [day0, day0 + 1, day0 + 2],
      status: "REQUESTED",
      // The item's refund value (itemListing's 100), agreed when requesting it (#32).
      agreedCompensation: 100,
      ...overrides,
    });
    // Inclusive range of epoch days, stored like a listing's availableDates.
    const days = (from, to) => Array.from({ length: to - from + 1 }, (_, i) => from + i);
    const offering = (availableDates, overrides = {}) => itemListing({ availableDates, ...overrides });
    /** assertFails, naming the [label] case when the write was accepted. */
    const refusedBooking = (label, write) =>
      assertFails(write).catch((error) => {
        throw new Error(`${label}: ${error.message}`);
      });

    test("a verified renter can request a booking for an existing listing", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      await assertSucceeds(setDoc(doc(verified(BOB), "bookings/b1"), booking()));
      await assertFails(setDoc(doc(unverified(BOB), "bookings/b2"), booking()));
      await assertFails(setDoc(doc(outsider(BOB), "bookings/b3"), booking()));
      await assertFails(setDoc(doc(signedOut(), "bookings/b4"), booking()));
    });

    test("no booking can be requested while either user has blocked the other (#642)", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      // Eve's block of Bob concerns neither party to this booking.
      await block(EVE, BOB);
      await assertSucceeds(setDoc(doc(verified(BOB), "bookings/b1"), booking()));

      await block(ALICE, BOB);
      await refusedBooking("the lender blocked the renter", setDoc(doc(verified(BOB), "bookings/b2"), booking()));
      await env.withSecurityRulesDisabled((context) =>
        deleteDoc(doc(context.firestore(), `users/${ALICE}/blocked/${BOB}`)),
      );
      await block(BOB, ALICE);
      await refusedBooking("the renter blocked the lender", setDoc(doc(verified(BOB), "bookings/b3"), booking()));
    });

    test("a block leaves the bookings already made to carry on (#642)", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      await block(ALICE, BOB);
      await block(BOB, ALICE);

      await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/requested"), { status: "DECLINED" }));
      const lender = doc(verified(ALICE), "bookings/confirmed");
      await assertSucceeds(updateDoc(lender, { lenderHandoverConfirmed: true }));
      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/confirmed"), { renterHandoverConfirmed: true }));
      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/confirmed"), { renterReturnConfirmed: true }));
      await assertSucceeds(updateDoc(lender, { lenderReturnConfirmed: true }));
    });

    test("a waiting request cannot be accepted once either user blocked the other (#642)", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));
      await seed("bookings/b2", booking({ renterUid: EVE, days: [day0 + 1, day0 + 2] }));
      const db = verified(ALICE);

      await block(ALICE, BOB);
      await refusedBooking("the lender blocked the renter", accept(db, "b1", [day0, day0 + 1]));
      await env.withSecurityRulesDisabled((context) =>
        deleteDoc(doc(context.firestore(), `users/${ALICE}/blocked/${BOB}`)),
      );
      await block(BOB, ALICE);
      await refusedBooking("the renter blocked the lender", accept(db, "b1", [day0, day0 + 1]));

      // The lender can still accept someone else's request, declining the blocked user's.
      await assertSucceeds(accept(db, "b2", [day0 + 1, day0 + 2], ["b1"]));
    });

    test("a block leaves a request to be withdrawn, and a confirmed booking to be cancelled (#642)", async () => {
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      await block(ALICE, BOB);

      await assertSucceeds(deleteDoc(doc(verified(BOB), "bookings/requested")));
      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/confirmed"), { status: "CANCELLED" }));
    });

    test("an item's booking keeps the listing's refund value as the agreed compensation", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      const db = verified(BOB);
      const { agreedCompensation, ...withoutAmount } = booking();
      await refusedBooking("no agreed compensation", setDoc(doc(db, "bookings/b1"), withoutAmount));
      await refusedBooking("a lower amount", setDoc(doc(db, "bookings/b2"), booking({ agreedCompensation: 1 })));
      await refusedBooking("a text amount", setDoc(doc(db, "bookings/b3"), booking({ agreedCompensation: "100" })));
      await assertSucceeds(setDoc(doc(db, "bookings/b4"), booking()));
    });

    test("a service's booking has no agreed compensation", async () => {
      await seed("listings/s1", serviceListing({ availableDates: days(day0, day0 + 2) }));
      const db = verified(BOB);
      const { agreedCompensation, ...serviceBooking } = booking({ listingId: "s1" });
      await refusedBooking(
        "an amount on a service",
        setDoc(doc(db, "bookings/b1"), booking({ listingId: "s1", agreedCompensation: 100 })),
      );
      await assertSucceeds(setDoc(doc(db, "bookings/b2"), serviceBooking));
    });

    test("a service is booked by the hour, from 1 to 12 a day, and an item never (#692)", async () => {
      await seed("listings/s1", serviceListing({ availableDates: days(day0, day0 + 2) }));
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      const db = verified(BOB);
      const { agreedCompensation, ...serviceBooking } = booking({ listingId: "s1" });
      const service = (hoursPerDay) => ({ ...serviceBooking, hoursPerDay });
      await assertSucceeds(setDoc(doc(db, "bookings/one"), service(1)));
      await assertSucceeds(setDoc(doc(db, "bookings/twelve"), service(12)));
      // Without hours, as the app booked services before: one hour a day.
      await assertSucceeds(setDoc(doc(db, "bookings/before"), serviceBooking));
      await refusedBooking("no hours", setDoc(doc(db, "bookings/b1"), service(0)));
      await refusedBooking("more than 12", setDoc(doc(db, "bookings/b2"), service(13)));
      await refusedBooking("part of an hour", setDoc(doc(db, "bookings/b3"), service(1.5)));
      await refusedBooking("hours as text", setDoc(doc(db, "bookings/b4"), service("3")));
      await refusedBooking("hours on an item", setDoc(doc(db, "bookings/b5"), booking({ hoursPerDay: 3 })));
    });

    test("neither party can change the hours once requested (#692)", async () => {
      const { agreedCompensation, ...serviceBooking } = booking({ listingId: "s1", hoursPerDay: 3 });
      await seed("listings/s1", serviceListing({ availableDates: days(day0, day0 + 2) }));
      await seed("bookings/b1", { ...serviceBooking, status: "CONFIRMED" });
      for (const uid of [ALICE, BOB]) {
        await refusedBooking(`${uid} changing the hours`, updateDoc(doc(verified(uid), "bookings/b1"), { hoursPerDay: 1 }));
      }
    });

    test("neither party can change the agreed compensation once requested", async () => {
      // "Frozen" (#32) comes from the update rule, which only lets the status and the handover and
      // return steps change: this keeps a later change to that rule from silently undoing it. The
      // amount rides on a status change a party can make alone, so the amount is the only reason
      // for the refusal (the plain changes at the end succeed): the lender's decline of a request,
      // or either party's cancel of a confirmed booking. A renter changes a request only by
      // withdrawing it, which deletes it (#400).
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      const lenderRequest = doc(verified(ALICE), "bookings/requested");
      await refusedBooking("requested: the lender raising it", updateDoc(lenderRequest, { agreedCompensation: 1000 }));
      await refusedBooking(
        "requested: the lender raising it while declining",
        updateDoc(lenderRequest, { status: "DECLINED", agreedCompensation: 1000 }),
      );
      await refusedBooking(
        "requested: the renter lowering it",
        updateDoc(doc(verified(BOB), "bookings/requested"), { agreedCompensation: 1 }),
      );
      const lender = doc(verified(ALICE), "bookings/confirmed");
      const renter = doc(verified(BOB), "bookings/confirmed");
      await refusedBooking("confirmed: the lender raising it", updateDoc(lender, { agreedCompensation: 1000 }));
      await refusedBooking(
        "confirmed: the lender raising it while cancelling",
        updateDoc(lender, { status: "CANCELLED", agreedCompensation: 1000 }),
      );
      await refusedBooking(
        "confirmed: the renter lowering it while cancelling",
        updateDoc(renter, { status: "CANCELLED", agreedCompensation: 1 }),
      );
      await refusedBooking(
        "confirmed: the renter removing it while cancelling",
        updateDoc(renter, { status: "CANCELLED", agreedCompensation: deleteField() }),
      );
      await assertSucceeds(updateDoc(lenderRequest, { status: "DECLINED" }));
      await assertSucceeds(updateDoc(renter, { status: "CANCELLED" }));
    });

    describe("payment (#557)", () => {
      // USDC through the RentalEscrow contract, at itemListing's price of 12.5 per day.
      const usdc = (overrides = {}) => booking({ paymentMethod: "USDC", agreedPrice: 12.5, ...overrides });
      // The escrow's mirror as the Cloud Functions of #559 write it (RentalEscrow.State).
      const payment = (state) => ({ state, amount: 37.5, txHash: "0xabc" });

      test("a booking is paid in cash by default, or in USDC at the listing's price", async () => {
        await seed("listings/l1", offering(days(day0, day0 + 2)));
        const db = verified(BOB);
        const { paymentMethod, ...legacy } = booking({ paymentMethod: "CASH" });
        await assertSucceeds(setDoc(doc(db, "bookings/legacy"), legacy));
        await assertSucceeds(setDoc(doc(db, "bookings/cash"), booking({ paymentMethod: "CASH" })));
        await assertSucceeds(setDoc(doc(db, "bookings/usdc"), usdc()));
        await refusedBooking("a price on cash", setDoc(doc(db, "bookings/b1"), booking({ agreedPrice: 12.5 })));
        const { agreedPrice, ...withoutPrice } = usdc();
        await refusedBooking("USDC without a price", setDoc(doc(db, "bookings/b2"), withoutPrice));
        await refusedBooking("USDC below the price", setDoc(doc(db, "bookings/b3"), usdc({ agreedPrice: 1 })));
        await refusedBooking("another method", setDoc(doc(db, "bookings/b4"), booking({ paymentMethod: "CARD" })));
      });

      test("nobody in the app writes the escrow's mirror, or changes the method or price", async () => {
        await seed("listings/l1", offering(days(day0, day0 + 2)));
        await refusedBooking(
          "paid on creation",
          setDoc(doc(verified(BOB), "bookings/new"), usdc({ payment: payment("FUNDED") })),
        );
        await seed("bookings/b1", usdc({ status: "CONFIRMED" }));
        for (const uid of [ALICE, BOB]) {
          const ref = doc(verified(uid), "bookings/b1");
          await refusedBooking(`${uid} marking it paid`, updateDoc(ref, { payment: payment("FUNDED") }));
          await refusedBooking(`${uid} switching to cash`, updateDoc(ref, { paymentMethod: "CASH" }));
          await refusedBooking(`${uid} changing the price`, updateDoc(ref, { agreedPrice: 1 }));
        }
      });

      test("a USDC booking is handed over only once paid into the escrow", async () => {
        await seed("bookings/unpaid", usdc({ status: "CONFIRMED" }));
        await seed("bookings/paid", usdc({ status: "CONFIRMED", payment: payment("FUNDED") }));
        await seed("bookings/released", usdc({ status: "CONFIRMED", payment: payment("RELEASED") }));
        await seed("bookings/refunded", usdc({ status: "CONFIRMED", payment: payment("REFUNDED") }));
        await refusedBooking(
          "handover before payment",
          updateDoc(doc(verified(ALICE), "bookings/unpaid"), { lenderHandoverConfirmed: true }),
        );
        // The money went back to the renter: nothing paid any more.
        await refusedBooking(
          "handover after a refund",
          updateDoc(doc(verified(ALICE), "bookings/refunded"), { lenderHandoverConfirmed: true }),
        );
        await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/paid"), { lenderHandoverConfirmed: true }));
        // Released early, the lender already has the money.
        await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/released"), { lenderHandoverConfirmed: true }));
      });

      test("on a funded escrow, the renter can ask for a refund and the lender say satisfied (#560)", async () => {
        const funded = (overrides = {}) => usdc({ status: "CONFIRMED", payment: payment("FUNDED"), ...overrides });
        await seed("bookings/funded", funded());
        await seed("bookings/returned", funded({ lenderHandoverConfirmed: true, renterHandoverConfirmed: true,
          renterReturnConfirmed: true, lenderReturnConfirmed: true }));
        await seed("bookings/unpaid", usdc({ status: "CONFIRMED" }));
        await seed("bookings/released", usdc({ status: "CONFIRMED", payment: payment("RELEASED"),
          lenderReturnConfirmed: true }));
        // syncEscrow never mirrors a request as funded, but the rules don't rely on it.
        await seed("bookings/request", funded({ status: "REQUESTED" }));
        const as = (uid, id) => doc(verified(uid), `bookings/${id}`);

        // Before anyone answers: repeating an answer already given changes nothing and is allowed,
        // like the handover steps, so these must run first.
        await refusedBooking("the lender asking a refund", updateDoc(as(ALICE, "returned"), { renterRefundRequested: true }));
        await refusedBooking("the renter saying satisfied for the lender", updateDoc(as(BOB, "returned"), { lenderSatisfied: true }));
        await assertSucceeds(updateDoc(as(BOB, "funded"), { renterRefundRequested: true }));
        await assertSucceeds(updateDoc(as(ALICE, "returned"), { lenderSatisfied: true }));

        await refusedBooking("satisfied before the return", updateDoc(as(ALICE, "funded"), { lenderSatisfied: true }));
        await refusedBooking("a refund on an unpaid booking", updateDoc(as(BOB, "unpaid"), { renterRefundRequested: true }));
        await refusedBooking("a refund once released", updateDoc(as(BOB, "released"), { renterRefundRequested: true }));
        await refusedBooking("taking an answer back", updateDoc(as(BOB, "funded"), { renterRefundRequested: false }));
        await refusedBooking(
          "an answer with another change",
          updateDoc(as(BOB, "returned"), { renterRefundRequested: true, payment: payment("REFUNDED") }),
        );
        await refusedBooking("an outsider", updateDoc(as(EVE, "funded"), { renterRefundRequested: true }));
        await refusedBooking("a refund on a request", updateDoc(as(BOB, "request"), { renterRefundRequested: true }));
      });

      test("a booking with money in the escrow can't be cancelled until it is refunded", async () => {
        await seed("bookings/funded", usdc({ status: "CONFIRMED", payment: payment("FUNDED") }));
        await seed("bookings/refunded", usdc({ status: "CONFIRMED", payment: payment("REFUNDED") }));
        await seed("bookings/unpaid", usdc({ status: "CONFIRMED" }));
        for (const uid of [ALICE, BOB]) {
          await refusedBooking(
            `${uid} cancelling a funded booking`,
            updateDoc(doc(verified(uid), "bookings/funded"), { status: "CANCELLED" }),
          );
        }
        await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/refunded"), { status: "CANCELLED" }));
        await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/unpaid"), { status: "CANCELLED" }));
      });
    });

    test("the renter and lender must match the authenticated user and listing owner", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      const db = verified(BOB);
      await assertFails(setDoc(doc(db, "bookings/b1"), booking({ renterUid: ALICE })));
      await assertFails(setDoc(doc(db, "bookings/b2"), booking({ lenderUid: BOB })));
      await assertFails(setDoc(doc(db, "bookings/b3"), booking({ listingId: "missing" })));
    });

    test("separate days can be booked together", async () => {
      await seed("listings/l1", offering([day0, day0 + 3, ...days(day0 + 7, day0 + 9)]));
      await assertSucceeds(
        setDoc(doc(verified(BOB), "bookings/b1"), booking({ days: [day0, day0 + 3, day0 + 7, day0 + 8, day0 + 9] })),
      );
    });

    test("every booked day counts towards the listing's maximum rental", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 9), { type: "ITEM", maxRentalDays: 3 }));
      const db = verified(BOB);
      await assertSucceeds(setDoc(doc(db, "bookings/b1"), booking({ days: [day0, day0 + 4, day0 + 9] })));
      // Four separate days, none of them next to another, are still four days.
      await assertFails(setDoc(doc(db, "bookings/b2"), booking({ days: [day0, day0 + 3, day0 + 6, day0 + 9] })));
    });

    test("a listing without maxRentalDays has no limit", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 9)));
      await assertSucceeds(setDoc(doc(verified(BOB), "bookings/b1"), booking({ days: days(day0, day0 + 9) })));
    });

    test("a paused listing cannot be booked", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2), { paused: true }));
      await assertFails(setDoc(doc(verified(BOB), "bookings/b1"), booking()));
    });

    test("an owner cannot book their own listing", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      await assertFails(
        setDoc(doc(verified(ALICE), "bookings/b1"), booking({ renterUid: ALICE, lenderUid: ALICE })),
      );
    });

    test("bookings have valid days, requested status and no extra fields", async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      // Every day used below is offered, so each refusal comes from the checks on the booking.
      await seed("listings/l1", offering([today - 1, today, ...days(day0, day0 + 2)]));
      const db = verified(BOB);
      await assertSucceeds(setDoc(doc(db, "bookings/one-day"), booking({ days: [day0] })));
      await assertSucceeds(setDoc(doc(db, "bookings/today"), booking({ days: [today, day0] })));
      await assertFails(setDoc(doc(db, "bookings/empty"), booking({ days: [] })));
      await assertFails(setDoc(doc(db, "bookings/not-a-list"), booking({ days: day0 })));
      await assertFails(setDoc(doc(db, "bookings/twice"), booking({ days: [day0, day0] })));
      await assertFails(setDoc(doc(db, "bookings/string"), booking({ days: [String(day0)] })));
      await assertFails(setDoc(doc(db, "bookings/past"), booking({ days: [today - 1, today] })));
      const { days: _, ...withoutDays } = booking();
      await assertFails(setDoc(doc(db, "bookings/missing"), withoutDays));
      // The first and last day of earlier versions are no longer accepted.
      await assertFails(setDoc(doc(db, "bookings/old-shape"), { ...withoutDays, startDate: day0, endDate: day0 }));
      await assertFails(setDoc(doc(db, "bookings/status"), booking({ status: "CONFIRMED" })));
      await assertFails(setDoc(doc(db, "bookings/extra"), booking({ extra: true })));
    });

    test("a booking with any day the listing does not offer is refused", async () => {
      await seed("listings/l1", offering([day0, day0 + 2, day0 + 4]));
      const db = verified(BOB);
      await assertSucceeds(setDoc(doc(db, "bookings/b1"), booking({ days: [day0, day0 + 2, day0 + 4] })));
      // A day in the middle, not only the first or last, is checked.
      await assertFails(setDoc(doc(db, "bookings/b2"), booking({ days: [day0, day0 + 1, day0 + 2] })));
      await assertFails(setDoc(doc(db, "bookings/b3"), booking({ days: [day0 + 1] })));
    });

    test("a listing without available days cannot be booked", async () => {
      await seed("listings/l1", itemListing());
      await assertFails(setDoc(doc(verified(BOB), "bookings/b1"), booking()));
    });

    test("a listing with an empty list of available days cannot be booked", async () => {
      await seed("listings/l1", offering([]));
      await assertFails(setDoc(doc(verified(BOB), "bookings/b1"), booking()));
    });

    test("only the first day is checked against today, so a later past day the listing offers is allowed", async () => {
      // Known limit (#346): rules cannot loop over the days. The app sends them earliest first and
      // never offers a past day.
      const today = Math.floor(Date.now() / 86_400_000);
      await seed("listings/l1", offering([today - 1, day0]));
      await assertSucceeds(setDoc(doc(verified(BOB), "bookings/b1"), booking({ days: [day0, today - 1] })));
    });

    test("verified lenders and renters can read their own bookings", async () => {
      await seed("bookings/b1", booking());
      const bookingsForLender = (db, lender) =>
        getDocs(query(collection(db, "bookings"), where("listingId", "==", "l1"), where("lenderUid", "==", lender)));
      const bookingsForRenter = (db, renter) =>
        getDocs(query(collection(db, "bookings"), where("listingId", "==", "l1"), where("renterUid", "==", renter)));

      await assertSucceeds(bookingsForLender(verified(ALICE), ALICE));
      await assertSucceeds(bookingsForRenter(verified(BOB), BOB));
      await assertFails(bookingsForLender(unverified(ALICE), ALICE));
      await assertSucceeds(getDoc(doc(verified(BOB), "bookings/b1")));
      await assertFails(getDoc(doc(verified("eve"), "bookings/b1")));
      await assertFails(getDocs(query(collection(verified(ALICE), "bookings"), where("listingId", "==", "l1"))));
    });

    // The Toolbox reads every booking of the lender's listings in one query (#196).
    test("a verified lender can list the bookings of all their listings, and only theirs", async () => {
      await seed("bookings/b1", booking());
      await seed("bookings/b2", booking({ listingId: "l2" }));
      const allForLender = (db, lender) =>
        getDocs(query(collection(db, "bookings"), where("lenderUid", "==", lender)));

      const listed = await assertSucceeds(allForLender(verified(ALICE), ALICE));
      assert.deepEqual(listed.docs.map((d) => d.id).sort(), ["b1", "b2"]);
      await assertFails(allForLender(verified(BOB), ALICE));
      await assertFails(allForLender(unverified(ALICE), ALICE));
      // A missing booking reads as missing to a verified user, so the accept's transaction can
      // read a request withdrawn meanwhile (#400); never to an unverified one.
      await assertSucceeds(getDoc(doc(verified(EVE), "bookings/never-written")));
      await assertFails(getDoc(doc(unverified(EVE), "bookings/never-written")));
    });

    test("renters and lenders can cancel confirmed bookings, but not requests", async () => {
      await seed("bookings/renter-requested", booking());
      await seed("bookings/renter-confirmed", booking({ status: "CONFIRMED" }));
      await seed("bookings/lender-requested", booking());
      await seed("bookings/lender-confirmed", booking({ status: "CONFIRMED" }));

      // A request is withdrawn or declined instead (#400).
      await assertFails(updateDoc(doc(verified(BOB), "bookings/renter-requested"), { status: "CANCELLED" }));
      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/renter-confirmed"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(verified(ALICE), "bookings/lender-requested"), { status: "CANCELLED" }));
      await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/lender-confirmed"), { status: "CANCELLED" }));
    });

    test("the renter withdraws a waiting request by deleting it", async () => {
      await seed("bookings/requested", booking());

      await assertSucceeds(deleteDoc(doc(verified(BOB), "bookings/requested")));
      let exists = true;
      await env.withSecurityRulesDisabled(async (context) => {
        exists = (await getDoc(doc(context.firestore(), "bookings/requested"))).exists();
      });
      assert.equal(exists, false);
    });

    test("only the verified renter withdraws, and only a request still waiting", async () => {
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      await seed("bookings/declined", booking({ status: "DECLINED" }));
      await seed("bookings/cancelled", booking({ status: "CANCELLED" }));

      await assertFails(deleteDoc(doc(verified(ALICE), "bookings/requested")));
      await assertFails(deleteDoc(doc(verified(EVE), "bookings/requested")));
      await assertFails(deleteDoc(doc(unverified(BOB), "bookings/requested")));
      await assertFails(deleteDoc(doc(verified(BOB), "bookings/confirmed")));
      await assertFails(deleteDoc(doc(verified(BOB), "bookings/declined")));
      await assertFails(deleteDoc(doc(verified(BOB), "bookings/cancelled")));
    });

    test("a finished request cannot be withdrawn", async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      await seed("bookings/finished", booking({ days: [today - 5, today - 3] }));
      await seed("bookings/ends-today", booking({ days: [today - 2, today] }));

      // Its days are history: the lender would hear of a withdrawal for days long gone.
      await assertFails(deleteDoc(doc(verified(BOB), "bookings/finished")));
      await assertSucceeds(deleteDoc(doc(verified(BOB), "bookings/ends-today")));
    });

    test("handover and return advance in order, by the responsible party, on legacy bookings", async () => {
      await seed("bookings/b1", booking({ status: "CONFIRMED" }));
      const lender = doc(verified(ALICE), "bookings/b1");
      const renter = doc(verified(BOB), "bookings/b1");
      const outsiderBooking = doc(verified(EVE), "bookings/b1");

      await assertFails(updateDoc(renter, { renterHandoverConfirmed: true }));
      await assertFails(updateDoc(renter, { renterReturnConfirmed: true }));
      await assertFails(updateDoc(lender, { lenderReturnConfirmed: true }));
      await assertFails(updateDoc(renter, { lenderHandoverConfirmed: true }));
      await assertFails(updateDoc(outsiderBooking, { lenderHandoverConfirmed: true }));
      await assertFails(updateDoc(doc(unverified(ALICE), "bookings/b1"), { lenderHandoverConfirmed: true }));
      await assertFails(updateDoc(lender, { lenderHandoverConfirmed: true, renterHandoverConfirmed: true }));

      await assertSucceeds(updateDoc(lender, { lenderHandoverConfirmed: true }));
      await assertSucceeds(updateDoc(lender, { lenderHandoverConfirmed: true }));
      await assertFails(updateDoc(lender, { status: "CANCELLED" }));
      await assertFails(updateDoc(renter, { status: "CANCELLED" }));
      await assertFails(updateDoc(lender, { lenderHandoverConfirmed: false }));
      await assertFails(updateDoc(renter, { renterReturnConfirmed: true }));
      await assertFails(updateDoc(lender, { renterHandoverConfirmed: true }));
      await assertSucceeds(updateDoc(renter, { renterHandoverConfirmed: true }));
      await assertFails(updateDoc(lender, { lenderReturnConfirmed: true }));
      await assertSucceeds(updateDoc(renter, { renterReturnConfirmed: true }));
      await assertFails(updateDoc(renter, { lenderReturnConfirmed: true }));
      await assertSucceeds(updateDoc(lender, { lenderReturnConfirmed: true }));
      await assertFails(updateDoc(renter, { status: "CANCELLED" }));

      const saved = (await getDoc(lender)).data();
      assert.equal(saved.lenderHandoverConfirmed, true);
      assert.equal(saved.renterHandoverConfirmed, true);
      assert.equal(saved.renterReturnConfirmed, true);
      assert.equal(saved.lenderReturnConfirmed, true);
    });

    describe("damage reports (#32)", () => {
      // An item handed over and brought back, waiting for the lender to close the return.
      const returned = (overrides = {}) =>
        booking({
          status: "CONFIRMED",
          lenderHandoverConfirmed: true,
          renterHandoverConfirmed: true,
          renterReturnConfirmed: true,
          ...overrides,
        });
      const report = (claim = {}, extra = {}) => ({
        damageClaim: { amount: 100, note: "Scratched case", reportedAt: serverTimestamp(), ...claim },
        lenderReturnConfirmed: true,
        ...extra,
      });

      test("the lender reports damage once, closing the return, and both parties see it", async () => {
        await seed("bookings/b1", returned());
        const lender = doc(verified(ALICE), "bookings/b1");
        await assertSucceeds(updateDoc(lender, report()));

        const seen = (await getDoc(doc(verified(BOB), "bookings/b1"))).data();
        assert.equal(seen.damageClaim.amount, 100);
        assert.equal(seen.damageClaim.note, "Scratched case");
        assert.equal(seen.lenderReturnConfirmed, true);
        // Final: no second report, no change to the first.
        await refusedBooking("a second report", updateDoc(lender, report({ note: "Also a dent" })));
      });

      test("only the lender, once the item is back, can report damage", async () => {
        await seed("bookings/b1", returned());
        await refusedBooking("by the renter", updateDoc(doc(verified(BOB), "bookings/b1"), report()));
        await refusedBooking("by an outsider", updateDoc(doc(verified(EVE), "bookings/b1"), report()));
        await seed("bookings/out", returned({ renterReturnConfirmed: false }));
        await refusedBooking("before the return", updateDoc(doc(verified(ALICE), "bookings/out"), report()));
        await seed("bookings/closed", returned({ lenderReturnConfirmed: true }));
        await refusedBooking("after the return was confirmed", updateDoc(doc(verified(ALICE), "bookings/closed"), report()));
        await seed("bookings/cancelled", returned({ status: "CANCELLED" }));
        await refusedBooking("on a cancelled booking", updateDoc(doc(verified(ALICE), "bookings/cancelled"), report()));
      });

      test("a report claims the agreed amount, with a note and the server time", async () => {
        await seed("bookings/b1", returned());
        const lender = doc(verified(ALICE), "bookings/b1");
        await refusedBooking("another amount", updateDoc(lender, report({ amount: 150 })));
        await refusedBooking("an empty note", updateDoc(lender, report({ note: "   " })));
        await refusedBooking("a 501-character note", updateDoc(lender, report({ note: "a".repeat(501) })));
        await refusedBooking("the phone's time", updateDoc(lender, report({ reportedAt: new Date() })));
        await refusedBooking("an extra field", updateDoc(lender, report({ paid: true })));
        await refusedBooking("without closing the return", updateDoc(lender, report({}, { lenderReturnConfirmed: false })));
        await refusedBooking("with another change", updateDoc(lender, report({}, { status: "CANCELLED" })));
        await assertSucceeds(updateDoc(lender, report({ note: "a".repeat(500) })));
      });

      test("a booking without an agreed compensation can only be confirmed", async () => {
        // A service, or an item booked before #32.
        const { agreedCompensation, ...legacy } = returned();
        await seed("bookings/legacy", legacy);
        const lender = doc(verified(ALICE), "bookings/legacy");
        await refusedBooking("a report", updateDoc(lender, report()));
        await assertSucceeds(updateDoc(lender, { lenderReturnConfirmed: true }));
      });
    });

    test("confirmations cannot be set on requests or cancelled bookings, or on creation", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 2)));
      await seed("bookings/requested", booking());
      await seed("bookings/cancelled", booking({ status: "CANCELLED" }));
      await assertFails(updateDoc(doc(verified(ALICE), "bookings/requested"), { lenderHandoverConfirmed: true }));
      await assertFails(updateDoc(doc(verified(ALICE), "bookings/cancelled"), { lenderHandoverConfirmed: true }));
      await assertFails(setDoc(doc(verified(BOB), "bookings/new"), booking({ lenderHandoverConfirmed: true })));
    });

    test("cancellation requires a verified renter or lender", async () => {
      await seed("bookings/requested", booking());

      await assertFails(updateDoc(doc(verified(EVE), "bookings/requested"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(unverified(BOB), "bookings/requested"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(unverified(ALICE), "bookings/requested"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(signedOut(), "bookings/requested"), { status: "CANCELLED" }));
    });

    test("cancellation rejects stale or invalid status transitions", async () => {
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      await seed("bookings/cancelled", booking({ status: "CANCELLED" }));

      await assertFails(updateDoc(doc(verified(BOB), "bookings/cancelled"), { status: "REQUESTED" }));
      await assertFails(updateDoc(doc(verified(BOB), "bookings/requested"), { status: "CONFIRMED" }));
      await assertFails(updateDoc(doc(verified(BOB), "bookings/requested"), { status: "INVALID" }));
      await assertFails(updateDoc(doc(verified(ALICE), "bookings/confirmed"), { status: "REQUESTED" }));
      // The lender cannot delete a request: they decline it.
      await assertFails(deleteDoc(doc(verified(ALICE), "bookings/requested")));
    });

    test("cancelling a cancelled booking changes nothing and is allowed to its renter and lender", async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      await seed("bookings/cancelled", booking({ status: "CANCELLED" }));
      await seed("bookings/finished", booking({ status: "CANCELLED", days: [today - 5, today - 3] }));

      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/cancelled"), { status: "CANCELLED" }));
      await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/cancelled"), { status: "CANCELLED" }));
      await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/finished"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(verified(EVE), "bookings/cancelled"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(unverified(BOB), "bookings/cancelled"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(verified(BOB), "bookings/cancelled"), { status: "CANCELLED", extra: true }));
    });

    test("a finished booking cannot be cancelled", async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      await seed("bookings/finished", booking({ status: "CONFIRMED", days: [today - 5, today - 3] }));
      await seed("bookings/ends-today", booking({ status: "CONFIRMED", days: [today - 2, today] }));

      await assertFails(updateDoc(doc(verified(BOB), "bookings/finished"), { status: "CANCELLED" }));
      await assertFails(updateDoc(doc(verified(ALICE), "bookings/finished"), { status: "CANCELLED" }));
      await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/ends-today"), { status: "CANCELLED" }));
    });

    test("cancellation cannot change fields other than status", async () => {
      await seed("bookings/b1", booking({ status: "CONFIRMED" }));
      const ref = doc(verified(BOB), "bookings/b1");

      await assertFails(updateDoc(ref, { status: "CANCELLED", days: [day0] }));
      await assertFails(updateDoc(ref, { status: "CANCELLED", extra: true }));
    });

    /** Accepting as the app does: confirm, take the days off the listing, decline the overlapping. */
    function accept(db, bookingId, bookedDays, declinedIds = []) {
      const batch = writeBatch(db);
      batch.update(doc(db, `bookings/${bookingId}`), { status: "CONFIRMED" });
      declinedIds.forEach((id) => batch.update(doc(db, `bookings/${id}`), { status: "DECLINED" }));
      batch.update(doc(db, "listings/l1"), {
        availableDates: arrayRemove(...bookedDays),
        bookedDates: arrayUnion(...bookedDays),
        bookingId,
      });
      return batch.commit();
    }

    // Cancels the confirmed booking and gives its days back to l1, as the app does (#399).
    function cancelConfirmed(db, bookingId, bookedDays) {
      const batch = writeBatch(db);
      batch.update(doc(db, `bookings/${bookingId}`), { status: "CANCELLED" });
      batch.update(doc(db, "listings/l1"), {
        availableDates: arrayUnion(...bookedDays),
        bookedDates: arrayRemove(...bookedDays),
        bookingId,
      });
      return batch.commit();
    }

    // Saved before every listing needed a photo (#675): its bookings still go through.
    test("a request on a listing without a photo can be accepted, and the booking cancelled", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5), { imagePaths: [] }));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));

      await assertSucceeds(accept(verified(ALICE), "b1", [day0, day0 + 1]));
      await assertSucceeds(cancelConfirmed(verified(BOB), "b1", [day0, day0 + 1]));

      const listing = (await getDoc(doc(verified(ALICE), "listings/l1"))).data();
      assert.deepEqual(listing.imagePaths, []);
      assert.deepEqual(listing.bookedDates, []);
    });

    test("the lender accepts a request and declines the requests that share its days", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));
      await seed("bookings/b2", booking({ renterUid: EVE, days: [day0 + 1, day0 + 2] }));
      await seed("bookings/b3", booking({ renterUid: EVE, days: [day0 + 4] }));
      const db = verified(ALICE);

      await assertSucceeds(accept(db, "b1", [day0, day0 + 1], ["b2"]));

      const status = async (id) => (await getDoc(doc(db, `bookings/${id}`))).data().status;
      assert.equal(await status("b1"), "CONFIRMED");
      assert.equal(await status("b2"), "DECLINED");
      assert.equal(await status("b3"), "REQUESTED");
      const listing = (await getDoc(doc(db, "listings/l1"))).data();
      assert.deepEqual(listing.availableDates, days(day0 + 2, day0 + 5));
      assert.deepEqual(listing.bookedDates, [day0, day0 + 1]);
      // The accepted days can no longer be requested; the others still can.
      await assertFails(setDoc(doc(verified(BOB), "bookings/b4"), booking({ days: [day0 + 1] })));
      await assertSucceeds(setDoc(doc(verified(BOB), "bookings/b5"), booking({ days: [day0 + 2] })));
    });

    test("the accept still succeeds when a renter withdraws an overlapping request just before it", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));
      await seed("bookings/b2", booking({ renterUid: EVE, days: [day0 + 1, day0 + 2] }));
      const db = verified(ALICE);
      // The lender's app read b2 as requested; its renter withdraws it before the accept is written.
      await assertSucceeds(deleteDoc(doc(verified(EVE), "bookings/b2")));

      // A missing request cannot be declined: the app's transaction reads b2 again and leaves it.
      // That read must find it missing, not be refused, or the whole accept would fail.
      const b2 = await assertSucceeds(getDoc(doc(db, "bookings/b2")));
      assert.equal(b2.exists(), false);
      await assertFails(accept(db, "b1", [day0, day0 + 1], ["b2"]));
      await assertSucceeds(accept(db, "b1", [day0, day0 + 1]));

      assert.equal((await getDoc(doc(db, "bookings/b1"))).data().status, "CONFIRMED");
    });

    test("a request is only confirmed when the same write moves all its days to the booked ones", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));
      const db = verified(ALICE);
      await assertFails(updateDoc(doc(db, "bookings/b1"), { status: "CONFIRMED" }));
      await assertFails(accept(db, "b1", [day0]));
      // Dropping the days without booking them, as before #399, is refused.
      const dropOnly = writeBatch(db);
      dropOnly.update(doc(db, "bookings/b1"), { status: "CONFIRMED" });
      dropOnly.update(doc(db, "listings/l1"), { availableDates: arrayRemove(day0, day0 + 1) });
      await assertFails(dropOnly.commit());
      await assertSucceeds(accept(db, "b1", [day0, day0 + 1]));
    });

    test("two requests sharing a day cannot both be accepted", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0, day0 + 1] }));
      await seed("bookings/b2", booking({ renterUid: EVE, days: [day0 + 1, day0 + 2] }));
      const db = verified(ALICE);
      await assertSucceeds(accept(db, "b1", [day0, day0 + 1]));
      // day0 + 1 is no longer offered, even though day0 + 2 still is.
      await assertFails(accept(db, "b2", [day0 + 1, day0 + 2]));
    });

    test("only the verified lender accepts, and only a request still waiting", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking({ days: [day0] }));
      // Their days are still offered: only their status stops them being accepted.
      await seed("bookings/confirmed", booking({ status: "CONFIRMED", days: [day0 + 3] }));
      await seed("bookings/cancelled", booking({ status: "CANCELLED", days: [day0 + 4] }));

      await assertFails(accept(verified(BOB), "b1", [day0]));
      await assertFails(accept(verified(EVE), "b1", [day0]));
      await assertFails(accept(unverified(ALICE), "b1", [day0]));
      await assertFails(accept(verified(ALICE), "confirmed", [day0 + 3]));
      await assertFails(accept(verified(ALICE), "cancelled", [day0 + 4]));
      await assertSucceeds(accept(verified(ALICE), "b1", [day0]));
    });

    describe("booked days (#399)", () => {
      // l1 offers day0 to day0 + 5; b1 was accepted for day0 and day0 + 1, which are booked.
      beforeEach(async () => {
        await seed("listings/l1", offering(days(day0 + 2, day0 + 5), {
          bookedDates: [day0, day0 + 1],
          bookingId: "b1",
        }));
        await seed("bookings/b1", booking({ status: "CONFIRMED", days: [day0, day0 + 1] }));
      });
      const listingOf = async (db) => (await getDoc(doc(db, "listings/l1"))).data();

      test("the owner cannot offer a booked day again", async () => {
        const db = verified(ALICE);
        await assertFails(updateDoc(doc(db, "listings/l1"), { availableDates: days(day0, day0 + 5) }));
        await assertFails(setDoc(doc(db, "listings/l1"), offering(days(day0 + 1, day0 + 5), {
          bookedDates: [day0, day0 + 1],
          bookingId: "b1",
        })));
        // Other days can still change.
        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { availableDates: days(day0 + 2, day0 + 3) }));
      });

      test("the owner cannot change the booked days or the booking that moved them", async () => {
        const db = verified(ALICE);
        await assertFails(updateDoc(doc(db, "listings/l1"), { bookedDates: [day0] }));
        await assertFails(updateDoc(doc(db, "listings/l1"), { bookedDates: [] , availableDates: days(day0, day0 + 5) }));
        await assertFails(updateDoc(doc(db, "listings/l1"), { bookingId: "other" }));
        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { paused: true }));
      });

      test("a new listing has no booked day", async () => {
        const db = verified(ALICE);
        await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), bookedDates: [day0] })));
        await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), bookingId: "b1" })));
      });

      test("the renter cancels a confirmed booking and its days are offered again", async () => {
        const db = verified(BOB);
        await assertSucceeds(cancelConfirmed(db, "b1", [day0, day0 + 1]));

        assert.equal((await getDoc(doc(db, "bookings/b1"))).data().status, "CANCELLED");
        const listing = await listingOf(db);
        assert.deepEqual([...listing.availableDates].sort((a, b) => a - b), days(day0, day0 + 5));
        assert.deepEqual(listing.bookedDates, []);
        // The days can be requested again.
        await assertSucceeds(setDoc(doc(verified(EVE), "bookings/b2"), booking({ renterUid: EVE, days: [day0] })));
      });

      test("the lender cancels a confirmed booking the same way", async () => {
        await assertSucceeds(cancelConfirmed(verified(ALICE), "b1", [day0, day0 + 1]));
        assert.deepEqual((await listingOf(verified(ALICE))).bookedDates, []);
      });

      test("a confirmed booking cannot be cancelled without giving its days back", async () => {
        await assertFails(updateDoc(doc(verified(BOB), "bookings/b1"), { status: "CANCELLED" }));
        await assertFails(cancelConfirmed(verified(BOB), "b1", [day0]));
      });

      test("only the booking's renter and lender move its days, and only those days", async () => {
        await assertFails(cancelConfirmed(verified(EVE), "b1", [day0, day0 + 1]));
        const bob = verified(BOB);
        // The renter gives back more than was booked.
        const more = writeBatch(bob);
        more.update(doc(bob, "bookings/b1"), { status: "CANCELLED" });
        more.update(doc(bob, "listings/l1"), {
          availableDates: arrayUnion(day0, day0 + 1, day0 + 9),
          bookedDates: arrayRemove(day0, day0 + 1),
          bookingId: "b1",
        });
        await assertFails(more.commit());
        // The renter changes something else on the lender's listing.
        const other = writeBatch(bob);
        other.update(doc(bob, "bookings/b1"), { status: "CANCELLED" });
        other.update(doc(bob, "listings/l1"), {
          availableDates: arrayUnion(day0, day0 + 1),
          bookedDates: arrayRemove(day0, day0 + 1),
          bookingId: "b1",
          title: "Mine now",
        });
        await assertFails(other.commit());
      });

      test("days cannot be moved without the booking's status changing with them", async () => {
        await assertFails(updateDoc(doc(verified(BOB), "listings/l1"), {
          availableDates: arrayUnion(day0, day0 + 1),
          bookedDates: arrayRemove(day0, day0 + 1),
          bookingId: "b1",
        }));
      });

      test("a confirmed booking on a deleted listing is cancelled without moving days", async () => {
        await env.withSecurityRulesDisabled((context) => deleteDoc(doc(context.firestore(), "listings/l1")));
        await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/b1"), { status: "CANCELLED" }));
      });

      test("the second of two simultaneous cancels succeeds, whoever sends it", async () => {
        // Each party's app still showed the booking confirmed, so each sends the whole move.
        await assertSucceeds(cancelConfirmed(verified(ALICE), "b1", [day0, day0 + 1]));
        await assertSucceeds(cancelConfirmed(verified(BOB), "b1", [day0, day0 + 1]));
        await assertSucceeds(cancelConfirmed(verified(ALICE), "b1", [day0, day0 + 1]));

        const listing = await listingOf(verified(ALICE));
        assert.deepEqual([...listing.availableDates].sort((a, b) => a - b), days(day0, day0 + 5));
        assert.deepEqual(listing.bookedDates, []);
      });

      test("a late second cancel cannot give back days booked again since", async () => {
        await assertSucceeds(cancelConfirmed(verified(ALICE), "b1", [day0, day0 + 1]));
        await seed("bookings/b2", booking({ renterUid: EVE, days: [day0] }));
        await assertSucceeds(accept(verified(ALICE), "b2", [day0]));

        // The renter's app still showed b1 confirmed.
        await assertFails(cancelConfirmed(verified(BOB), "b1", [day0, day0 + 1]));
        assert.deepEqual((await listingOf(verified(ALICE))).bookedDates, [day0]);
      });

      test("a booking on another listing cannot move this listing's days", async () => {
        await seed("bookings/elsewhere", booking({ listingId: "l2", status: "CONFIRMED", days: [day0, day0 + 1] }));
        await assertFails(cancelConfirmed(verified(BOB), "elsewhere", [day0, day0 + 1]));
      });

      test("a listing recreated under the same id by someone else gets no days from the old booking", async () => {
        // Clients choose listing ids, so Eve can recreate l1 once Alice deleted it.
        await env.withSecurityRulesDisabled((context) => deleteDoc(doc(context.firestore(), "listings/l1")));
        await seed("listings/l1", offering(days(day0 + 2, day0 + 5), { ownerUid: EVE }));

        await assertFails(cancelConfirmed(verified(BOB), "b1", [day0, day0 + 1]));
        await assertFails(cancelConfirmed(verified(ALICE), "b1", [day0, day0 + 1]));
        assert.deepEqual((await listingOf(verified(EVE))).availableDates, days(day0 + 2, day0 + 5));
        // The booking is cancelled as on a deleted listing, without moving any day.
        await assertSucceeds(updateDoc(doc(verified(BOB), "bookings/b1"), { status: "CANCELLED" }));
      });

      test("a cancel may give back days past the offered limit, and the owner can still pause", async () => {
        // A full year is offered besides the two booked days.
        await seed("listings/l1", offering(days(day0 + 2, day0 + 367), { bookedDates: [day0, day0 + 1], bookingId: "b1" }));
        const db = verified(ALICE);

        await assertSucceeds(cancelConfirmed(verified(BOB), "b1", [day0, day0 + 1]));
        assert.equal((await listingOf(db)).availableDates.length, 368);

        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { paused: true }));
        // Changing the offered days still has to respect the limit.
        await assertFails(updateDoc(doc(db, "listings/l1"), { availableDates: days(day0 + 1, day0 + 367) }));
        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { availableDates: days(day0, day0 + 365) }));
      });

      test("past booked days never stop the owner editing or pausing a busy listing", async () => {
        // More booked days than a listing may offer: they only ever accumulate.
        const past = days(day0 - 500, day0 - 101);
        await seed("listings/l1", offering(days(day0 + 2, day0 + 5), { bookedDates: past, bookingId: "b1" }));
        const db = verified(ALICE);

        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { paused: true }));
        await assertSucceeds(updateDoc(doc(db, "listings/l1"), { availableDates: days(day0 + 2, day0 + 3) }));
      });
    });

    test("the lender declines a waiting request, changing nothing else", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/b1", booking());
      const db = verified(ALICE);

      await assertFails(updateDoc(doc(db, "bookings/b1"), { status: "DECLINED", days: [day0] }));
      await assertSucceeds(updateDoc(doc(db, "bookings/b1"), { status: "DECLINED" }));

      assert.equal((await getDoc(doc(db, "bookings/b1"))).data().status, "DECLINED");
      // The listing keeps its days: a declined request never took them.
      const listing = (await getDoc(doc(db, "listings/l1"))).data();
      assert.deepEqual(listing.availableDates, days(day0, day0 + 5));
    });

    test("only the verified lender declines, and only a request still waiting", async () => {
      await seed("bookings/requested", booking());
      await seed("bookings/confirmed", booking({ status: "CONFIRMED" }));
      await seed("bookings/cancelled", booking({ status: "CANCELLED" }));
      const decline = (db, id) => updateDoc(doc(db, `bookings/${id}`), { status: "DECLINED" });

      await assertFails(decline(verified(BOB), "requested"));
      await assertFails(decline(verified(EVE), "requested"));
      await assertFails(decline(unverified(ALICE), "requested"));
      await assertFails(decline(verified(ALICE), "confirmed"));
      await assertFails(decline(verified(ALICE), "cancelled"));
      await assertSucceeds(decline(verified(ALICE), "requested"));
    });

    test("a finished request cannot be declined", async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      await seed("bookings/finished", booking({ days: [today - 5, today - 3] }));
      await seed("bookings/ends-today", booking({ days: [today - 2, today] }));
      const decline = (id) => updateDoc(doc(verified(ALICE), `bookings/${id}`), { status: "DECLINED" });

      await assertFails(decline("finished"));
      await assertSucceeds(decline("ends-today"));
    });

    test("declining a declined request changes nothing and is allowed to its lender", async () => {
      await seed("bookings/declined", booking({ status: "DECLINED" }));

      await assertSucceeds(updateDoc(doc(verified(ALICE), "bookings/declined"), { status: "DECLINED" }));
      await assertFails(updateDoc(doc(verified(BOB), "bookings/declined"), { status: "DECLINED" }));
    });

    test("a declined request cannot be cancelled, accepted or asked again", async () => {
      await seed("listings/l1", offering(days(day0, day0 + 5)));
      await seed("bookings/declined", booking({ status: "DECLINED", days: [day0] }));
      const declined = (db) => doc(db, "bookings/declined");

      await assertFails(updateDoc(declined(verified(BOB)), { status: "CANCELLED" }));
      await assertFails(updateDoc(declined(verified(ALICE)), { status: "CANCELLED" }));
      await assertFails(updateDoc(declined(verified(BOB)), { status: "REQUESTED" }));
      await assertFails(accept(verified(ALICE), "declined", [day0]));
    });
  });

  test("a verified user can create a service listing", async () => {
    await assertSucceeds(setDoc(doc(verified(ALICE), "listings/l1"), serviceListing({ imagePaths: photo("l1") })));
  });

  test("an unverified user or non-EPFL account cannot create a listing", async () => {
    await assertFails(setDoc(doc(unverified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1") })));
    await assertFails(setDoc(doc(outsider(ALICE), "listings/l2"), itemListing({ imagePaths: photo("l2") })));
  });

  test("a user cannot create a listing owned by someone else", async () => {
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1"), ownerUid: BOB })),
    );
  });

  test("a title is non-empty text", async () => {
    const db = verified(ALICE);
    await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), title: "" })));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), title: 42 })));
  });

  test("a title or description cannot be blank when creating", async () => {
    const db = verified(ALICE);
    await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), title: "   " })));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), description: "" })));
    await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), description: " \n\t " })));
  });

  test("a description is text", async () => {
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1"), description: 42 })),
    );
  });

  test("a price is a number above 0", async () => {
    const db = verified(ALICE);
    await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), price: 0 })));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), price: "12" })));
  });

  test("an item needs a refund value above 0", async () => {
    const db = verified(ALICE);
    const { refundValue, ...withoutRefund } = itemListing({ imagePaths: photo("l1") });
    await assertFails(setDoc(doc(db, "listings/l1"), withoutRefund));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), refundValue: 0 })));
  });

  test("a service cannot have a refund value", async () => {
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), serviceListing({ imagePaths: photo("l1"), refundValue: 10 })),
    );
  });

  // Same bounds as ListingRules.MAX_RENTAL_DAYS in the app. Without it (no limit), an item is
  // still valid: see "a verified user can create an item listing".
  test("an item can have a rental duration of 1 to 180 days", async () => {
    const db = verified(ALICE);
    await assertSucceeds(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), maxRentalDays: 1 })));
    await assertSucceeds(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), maxRentalDays: 180 })));
  });

  test("a rental duration is a whole number of days from 1 to 180", async () => {
    const db = verified(ALICE);
    await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), maxRentalDays: 0 })));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), maxRentalDays: 181 })));
    await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), maxRentalDays: 1.5 })));
    await assertFails(setDoc(doc(db, "listings/l4"), itemListing({ imagePaths: photo("l4"), maxRentalDays: "7" })));
  });

  test("a service cannot have a rental duration", async () => {
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), serviceListing({ imagePaths: photo("l1"), maxRentalDays: 7 })),
    );
  });

  test("an edit keeps the rental duration checks", async () => {
    await seed("listings/l1", itemListing());
    await seed("listings/s1", serviceListing());
    const db = verified(ALICE);
    await assertSucceeds(updateDoc(doc(db, "listings/l1"), { maxRentalDays: 14 }));
    await assertFails(updateDoc(doc(db, "listings/l1"), { maxRentalDays: 181 }));
    await assertFails(updateDoc(doc(db, "listings/l1"), { maxRentalDays: 1.5 }));
    await assertFails(updateDoc(doc(db, "listings/s1"), { maxRentalDays: 7 }));
  });

  test("a listing can store up to 366 available days", async () => {
    const db = verified(ALICE);
    const year = Array.from({ length: 366 }, (_, day) => 20770 + day);
    await assertSucceeds(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), availableDates: [20770, 20771] })));
    await assertSucceeds(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), availableDates: year })));
    await assertSucceeds(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), availableDates: [] })));
    await assertSucceeds(setDoc(doc(db, "listings/s1"), serviceListing({ imagePaths: photo("s1"), availableDates: [20770] })));
  });

  test("available days are a list of at most 366 different days", async () => {
    const db = verified(ALICE);
    const tooMany = Array.from({ length: 367 }, (_, day) => 20770 + day);
    await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), availableDates: tooMany })));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), availableDates: [20770, 20770] })));
    await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), availableDates: "tomorrow" })));
    await assertFails(setDoc(doc(db, "listings/l4"), itemListing({ imagePaths: photo("l4"), availableDates: 20770 })));
  });

  test("an edit keeps the available days checks, and can remove them", async () => {
    await seed("listings/l1", itemListing({ availableDates: [20770] }));
    const listing = doc(verified(ALICE), "listings/l1");
    await assertSucceeds(updateDoc(listing, { availableDates: [20771, 20772] }));
    await assertFails(updateDoc(listing, { availableDates: [20771, 20771] }));
    await assertSucceeds(updateDoc(listing, { availableDates: deleteField() }));
  });

  // On the app's 0.005° grid, as ListingLocation.approximate() stores it (#23, #666): the snap of
  // exactRolex.
  const epfl = { latitude: 46.52, longitude: 6.565, name: "Rolex Learning Center" };
  // The exact point a lender picked, before snapping.
  const exactRolex = { latitude: 46.5191, longitude: 6.5668, name: "Rolex Learning Center" };

  // Every location a listing must not store, on create and on update alike.
  const invalidLocations = {
    "latitude above 90": { ...epfl, latitude: 90.0001 },
    "latitude below -90": { ...epfl, latitude: -90.0001 },
    "longitude above 180": { ...epfl, longitude: 180.0001 },
    "longitude below -180": { ...epfl, longitude: -180.0001 },
    "NaN latitude": { ...epfl, latitude: NaN },
    "NaN longitude": { ...epfl, longitude: NaN },
    "text latitude": { ...epfl, latitude: "46.5" },
    "text longitude": { ...epfl, longitude: "6.5" },
    "missing latitude": { longitude: 6.5668, name: "EPFL" },
    "missing longitude": { latitude: 46.5191, name: "EPFL" },
    "missing name": { latitude: 46.5191, longitude: 6.5668 },
    "empty name": { ...epfl, name: "" },
    "blank name": { ...epfl, name: "   " },
    "name of 81 characters": { ...epfl, name: "a".repeat(81) },
    "name that is not text": { ...epfl, name: 42 },
    "extra key": { ...epfl, address: "Route Cantonale" },
    "text instead of a map": "Rolex Learning Center",
    "list instead of a map": [46.5191, 6.5668],
  };

  /** assertFails, naming the [label] case when the write was accepted. */
  const refused = (label, write) =>
    assertFails(write).catch((error) => {
      throw new Error(`${label}: ${error.message}`);
    });

  test("a listing can have no location or a valid one, up to the bounds", async () => {
    const db = verified(ALICE);
    await assertSucceeds(setDoc(doc(db, "listings/none"), itemListing({ imagePaths: photo("none") })));
    await assertSucceeds(setDoc(doc(db, "listings/epfl"), itemListing({ imagePaths: photo("epfl"), location: epfl })));
    await assertSucceeds(
      setDoc(doc(db, "listings/max"), serviceListing({ imagePaths: photo("max"), location: { latitude: 90, longitude: 180, name: "a".repeat(80) } })),
    );
    await assertSucceeds(
      setDoc(doc(db, "listings/min"), itemListing({ imagePaths: photo("min"), location: { latitude: -90, longitude: -180, name: "South" } })),
    );
  });

  test("a listing cannot be created with an invalid location", async () => {
    const db = verified(ALICE);
    for (const [label, location] of Object.entries(invalidLocations)) {
      await refused(label, setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), location })));
      await refused(label, setDoc(doc(db, "listings/s1"), serviceListing({ imagePaths: photo("s1"), location })));
    }
  });

  test("an edit keeps the location checks, and can add, change or remove it", async () => {
    await seed("listings/l1", itemListing());
    const listing = doc(verified(ALICE), "listings/l1");
    await assertSucceeds(updateDoc(listing, { location: epfl }));
    await assertSucceeds(updateDoc(listing, { location: { latitude: -90, longitude: 180, name: "Edge" } }));
    for (const [label, location] of Object.entries(invalidLocations)) {
      await refused(label, updateDoc(listing, { location }));
    }
    await assertSucceeds(updateDoc(listing, { location: deleteField() }));
  });

  test("a new listing can only store the approximate point", async () => {
    const db = verified(ALICE);
    await refused("exact point", setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), location: exactRolex })));
    await refused(
      "exact longitude",
      setDoc(doc(db, "listings/s1"), serviceListing({ imagePaths: photo("s1"), location: { ...epfl, longitude: 6.5668 } })),
    );
    await assertSucceeds(
      setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), location: { latitude: 46.525, longitude: 6.565, name: "North" } })),
    );
    // Whole and negative degrees are on the grid too.
    await assertSucceeds(
      setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), location: { latitude: -33.855, longitude: 151.215, name: "Opera" } })),
    );
    await assertSucceeds(
      setDoc(doc(db, "listings/l4"), itemListing({ imagePaths: photo("l4"), location: { latitude: 46, longitude: -6, name: "Whole" } })),
    );
  });

  test("a point on the earlier 0.02° grid is still accepted", async () => {
    const old = { latitude: 46.52, longitude: 6.56, name: "Rolex Learning Center" };
    await assertSucceeds(setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1"), location: old })));
    await seed("listings/l2", itemListing({ location: epfl }));
    await assertSucceeds(updateDoc(doc(verified(ALICE), "listings/l2"), { location: old }));
  });

  test("an edit cannot move the location to an exact point", async () => {
    await seed("listings/l1", itemListing({ location: epfl }));
    const listing = doc(verified(ALICE), "listings/l1");
    await refused("exact point", updateDoc(listing, { location: exactRolex }));
    await refused("exact longitude", updateDoc(listing, { location: { ...epfl, longitude: 6.5668 } }));
    await assertSucceeds(
      updateDoc(listing, { location: { latitude: 46.535, longitude: 6.585, name: "Renens" } }),
    );
    await assertSucceeds(
      updateDoc(listing, { location: { latitude: -33.855, longitude: 151.215, name: "Opera" } }),
    );
  });

  test("a listing saved before the grid can still be paused and edited without moving it", async () => {
    // Written before #23, with the exact point.
    await seed("listings/old", itemListing({ location: exactRolex }));
    const listing = doc(verified(ALICE), "listings/old");
    await assertSucceeds(updateDoc(listing, { paused: true }));
    await assertSucceeds(updateDoc(listing, { title: "Drill, renamed" }));
    // Moving it again must snap it, and snapping it is accepted.
    await refused("another exact point", updateDoc(listing, { location: { ...exactRolex, latitude: 46.5201 } }));
    await assertSucceeds(updateDoc(listing, { location: epfl }));
  });

  test("a listing is an ITEM or a SERVICE", async () => {
    await assertFails(setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1"), type: "CAR" })));
  });

  test("every supported category can be used for its listing type", async () => {
    const db = verified(ALICE);
    const validCategories = [
      ["item_tools", itemListing],
      ["item_electronics", itemListing],
      ["item_books", itemListing],
      ["item_sports", itemListing],
      ["item_kitchen", itemListing],
      ["item_other", itemListing],
      ["service_tutoring", serviceListing],
      ["service_repairs", serviceListing],
      ["service_moving_help", serviceListing],
      ["service_gardening", serviceListing],
      ["service_cleaning", serviceListing],
      ["service_other", serviceListing],
    ];

    for (const [index, [category, listing]] of validCategories.entries()) {
      await assertSucceeds(
        setDoc(doc(db, `listings/category-${index}`), listing({ category, imagePaths: photo(`category-${index}`) })),
      );
    }
  });

  test("a listing category must belong to its type", async () => {
    const db = verified(ALICE);
    await assertFails(
      setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: photo("l1"), category: "service_tutoring" })),
    );
    await assertFails(
      setDoc(doc(db, "listings/l2"), serviceListing({ imagePaths: photo("l2"), category: "item_tools" })),
    );
    await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), category: "unknown" })));
  });

  test("a listing has at most 5 images", async () => {
    const db = verified(ALICE);
    const paths = (listingId, n) =>
      Array.from({ length: n }, (_, i) => `listings/${ALICE}/${listingId}/images/${i}`);
    await assertSucceeds(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: paths("l1", 5) })));
    // A sixth image has nowhere to go: there is no images/5.
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: paths("l2", 6) })));
    // Nor can the five allowed paths be padded with a repeat.
    const repeated = [...paths("l3", 5), `listings/${ALICE}/l3/images/0`];
    await assertFails(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: repeated })));
  });

  describe("photos (#675)", () => {
    test("a new item or service needs at least one photo", async () => {
      const db = verified(ALICE);
      await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: [] })));
      await assertFails(setDoc(doc(db, "listings/s1"), serviceListing({ imagePaths: [] })));
      await assertSucceeds(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2") })));
      await assertSucceeds(setDoc(doc(db, "listings/s2"), serviceListing({ imagePaths: photo("s2") })));
    });

    test("an edit cannot remove the last photo", async () => {
      await seed("listings/l1", itemListing({ imagePaths: photo("l1") }));
      await seed("listings/s1", serviceListing({ imagePaths: photo("s1") }));
      const db = verified(ALICE);
      await assertFails(updateDoc(doc(db, "listings/l1"), { imagePaths: [] }));
      await assertFails(setDoc(doc(db, "listings/l1"), itemListing({ title: "Hammer drill", imagePaths: [] })));
      await assertFails(updateDoc(doc(db, "listings/s1"), { imagePaths: [] }));
      // Replacing it is fine.
      await assertSucceeds(updateDoc(doc(db, "listings/l1"), { imagePaths: [`listings/${ALICE}/l1/images/1`] }));
    });

    // Saved before every listing needed a photo: what leaves its photos as they are still works.
    test("a listing saved without a photo can still be paused, resumed and edited", async () => {
      await seed("listings/l1", itemListing({ imagePaths: [] }));
      const listing = doc(verified(ALICE), "listings/l1");
      await assertSucceeds(updateDoc(listing, { paused: true }));
      await assertSucceeds(updateDoc(listing, { paused: false }));
      await assertSucceeds(updateDoc(listing, { title: "Hammer drill" }));
      await assertSucceeds(setDoc(listing, itemListing({ title: "Hammer drill", price: 15, imagePaths: [] })));
    });

    test("a listing saved without a photo can get one, and then keeps it", async () => {
      await seed("listings/l1", itemListing({ imagePaths: [] }));
      const listing = doc(verified(ALICE), "listings/l1");
      await assertSucceeds(updateDoc(listing, { imagePaths: photo("l1") }));
      await assertFails(updateDoc(listing, { imagePaths: [] }));
    });
  });

  test("a listing names each image once", async () => {
    const image = `listings/${ALICE}/l1/images/0`;
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: [image, image] })),
    );
  });

  test("a listing's images are its own Storage paths, not URLs", async () => {
    const db = verified(ALICE);
    await assertFails(
      setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: [`listings/${ALICE}/l2/images/0`] })),
    );
    await assertFails(
      setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: [`listings/${BOB}/l1/images/0`] })),
    );
    await assertFails(
      setDoc(doc(db, "listings/l1"), itemListing({ imagePaths: ["https://example.com/0.jpg"] })),
    );
    // The old field held download URLs, which work for anyone who has them.
    const { imagePaths, ...withoutPaths } = itemListing();
    await assertFails(
      setDoc(doc(db, "listings/l1"), { ...withoutPaths, imageUrls: ["https://example.com/0.jpg"] }),
    );
  });

  test("a listing cannot hold unknown fields", async () => {
    await assertFails(
      setDoc(doc(verified(ALICE), "listings/l1"), itemListing({ imagePaths: photo("l1"), featured: true })),
    );
  });

  test("a verified user can read listings", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(getDoc(doc(verified(BOB), "listings/l1")));
    await assertSucceeds(getDocs(collection(verified(BOB), "listings")));
  });

  test("an unverified, non-EPFL or signed-out user cannot read listings", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(getDoc(doc(unverified(BOB), "listings/l1")));
    await assertFails(getDoc(doc(outsider(BOB), "listings/l1")));
    await assertFails(getDoc(doc(signedOut(), "listings/l1")));
  });

  test("the owner can edit their listing", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(
      updateDoc(doc(verified(ALICE), "listings/l1"), { title: "Hammer drill", price: 15 }),
    );
  });

  test("an edit must keep the listing valid", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(updateDoc(doc(verified(ALICE), "listings/l1"), { price: -1 }));
  });

  test("an edit cannot blank the title or description", async () => {
    await seed("listings/l1", itemListing());
    const ref = doc(verified(ALICE), "listings/l1");
    await assertFails(updateDoc(ref, { title: "" }));
    await assertFails(updateDoc(ref, { title: "   " }));
    await assertFails(updateDoc(ref, { description: "" }));
    await assertFails(updateDoc(ref, { description: "   " }));
  });

  test("an edit with a trimmed, non-empty description succeeds", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(
      updateDoc(doc(verified(ALICE), "listings/l1"), { description: "Cordless drill, 18 V" }),
    );
  });

  test("the owner can save their whole listing again with changed photos", async () => {
    // What updateListing writes: images/1 removed, a new photo in the unused images/2.
    const image = (i) => `listings/${ALICE}/l1/images/${i}`;
    await seed("listings/l1", itemListing({ imagePaths: [image(0), image(1)] }));
    await assertSucceeds(
      setDoc(
        doc(verified(ALICE), "listings/l1"),
        itemListing({ title: "Hammer drill", imagePaths: [image(0), image(2)] }),
      ),
    );
  });

  test("an edit cannot point to an image outside images/0 to images/4", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      setDoc(
        doc(verified(ALICE), "listings/l1"),
        itemListing({ imagePaths: [`listings/${ALICE}/l1/images/5`] }),
      ),
    );
  });

  test("the owner cannot hand their listing to someone else", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(updateDoc(doc(verified(ALICE), "listings/l1"), { ownerUid: BOB }));
  });

  test("the owner cannot turn an item into a service", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(setDoc(doc(verified(ALICE), "listings/l1"), serviceListing({ imagePaths: photo("l1") })));
  });

  test("an unverified owner cannot edit or delete their listing", async () => {
    await seed("listings/l1", itemListing());
    const db = unverified(ALICE);
    await assertFails(updateDoc(doc(db, "listings/l1"), { title: "Hammer drill" }));
    await assertFails(deleteDoc(doc(db, "listings/l1")));
  });

  test("another user cannot edit a listing", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(updateDoc(doc(verified(BOB), "listings/l1"), { title: "Mine now" }));
  });

  test("the owner can delete their listing", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(deleteDoc(doc(verified(ALICE), "listings/l1")));
  });

  test("another user cannot delete a listing", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(deleteDoc(doc(verified(BOB), "listings/l1")));
  });

  // Browse queries paused == false, so a listing without the field would never show.
  test("a listing must say whether it is paused", async () => {
    const db = verified(ALICE);
    const { paused, ...withoutPaused } = itemListing({ imagePaths: photo("l1") });
    await assertFails(setDoc(doc(db, "listings/l1"), withoutPaused));
    await assertFails(setDoc(doc(db, "listings/l2"), itemListing({ imagePaths: photo("l2"), paused: "false" })));
    await assertSucceeds(setDoc(doc(db, "listings/l3"), itemListing({ imagePaths: photo("l3"), paused: true })));
  });

  test("the owner can pause and resume their listing", async () => {
    await seed("listings/l1", itemListing());
    const listing = doc(verified(ALICE), "listings/l1");
    await assertSucceeds(updateDoc(listing, { paused: true }));
    await assertSucceeds(updateDoc(listing, { paused: false }));
    await assertFails(updateDoc(listing, { paused: null }));
  });

  test("an edit cannot remove the pause state", async () => {
    await seed("listings/l1", itemListing());
    const { paused, ...withoutPaused } = itemListing({ title: "Hammer drill" });
    await assertFails(setDoc(doc(verified(ALICE), "listings/l1"), withoutPaused));
  });

  // The app edits with update() and leaves "paused" out, so a pause made meanwhile on another
  // device stays. A rental limit the owner removed is deleted with deleteField().
  test("an edit without the pause state keeps it", async () => {
    await seed("listings/l1", itemListing({ paused: true, maxRentalDays: 7 }));
    const listing = doc(verified(ALICE), "listings/l1");
    await assertSucceeds(
      updateDoc(listing, { title: "Hammer drill", maxRentalDays: deleteField() }),
    );
    const stored = (await getDoc(listing)).data();
    assert.equal(stored.paused, true);
    assert.equal("maxRentalDays" in stored, false);
  });

  test("only a verified owner can pause a listing", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(updateDoc(doc(verified(BOB), "listings/l1"), { paused: true }));
    await assertFails(updateDoc(doc(unverified(ALICE), "listings/l1"), { paused: true }));
  });
});

describe("admins (#561)", () => {
  test("nobody in the app can read, list or write the admins, not even an admin", async () => {
    await seed(`admins/${ALICE}`, { addedAt: 1 });
    for (const db of [verified(ALICE), verified(BOB), signedOut()]) {
      await assertFails(getDoc(doc(db, `admins/${ALICE}`)));
      await assertFails(getDocs(collection(db, "admins")));
      await assertFails(setDoc(doc(db, `admins/${BOB}`), { addedAt: 1 }));
    }
    await assertFails(deleteDoc(doc(verified(ALICE), `admins/${ALICE}`)));
  });
});

// Alice rented Bob's item in booking b1; each of them may review the other once it is completed.
describe("reviews", () => {
  /** Booking b1 once the lender confirmed the return. */
  const completed = {
    listingId: "l1",
    renterUid: ALICE,
    lenderUid: BOB,
    days: [20000, 20001],
    status: "CONFIRMED",
    lenderReturnConfirmed: true,
  };
  const completedBooking = (overrides = {}) => seed("bookings/b1", { ...completed, ...overrides });
  /** The server's UTC day, as the rules get it from request.time. */
  const today = () => Math.floor(Date.now() / 86_400_000);
  /** The six fields FirebaseReviewRepository writes. */
  const review = (author, subject, overrides = {}) => ({
    bookingId: "b1",
    authorUid: author,
    subjectUid: subject,
    rating: 4,
    comment: "Worked fine.",
    createdAt: serverTimestamp(),
    ...overrides,
  });
  /** Writes a review as its author, at the id the app uses. */
  const submit = (db, author, subject, overrides = {}, id = `b1_${author}`) =>
    setDoc(doc(db, `reviews/${id}`), review(author, subject, overrides));

  describe("writing", () => {
    beforeEach(() => completedBooking());

    test("the renter can review the lender of a completed booking", async () => {
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
    });

    test("the lender can review the renter of a completed booking", async () => {
      await assertSucceeds(submit(verified(BOB), BOB, ALICE));
    });

    test("both parties can still review each other after a block (#642)", async () => {
      await block(ALICE, BOB);
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
      await assertSucceeds(submit(verified(BOB), BOB, ALICE));
    });

    test("a review can have an empty comment", async () => {
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB, { comment: "" }));
    });

    test("a review can have a 500-character comment", async () => {
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB, { comment: "a".repeat(500) }));
    });

    test("a review cannot have a 501-character comment", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { comment: "a".repeat(501) }));
    });

    test("a review comment must be a string", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { comment: 5 }));
    });

    test("a review can rate 1 or 5", async () => {
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB, { rating: 1 }));
      await assertSucceeds(submit(verified(BOB), BOB, ALICE, { rating: 5 }));
    });

    test("a review cannot rate 0 or 6", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 0 }));
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 6 }));
    });

    test("a review rating must be a whole number", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 4.5 }));
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: "5" }));
    });

    test("a review cannot miss a field", async () => {
      const { comment, ...withoutComment } = review(ALICE, BOB);
      await assertFails(setDoc(doc(verified(ALICE), `reviews/b1_${ALICE}`), withoutComment));
    });

    test("a review cannot have a seventh field", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { listingId: "l1" }));
    });

    // The server adds these two fields (#611); a client never writes them.
    test("a client cannot create a review already marked visible", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { visible: true }));
    });

    test("a client cannot create a review carrying its subject's role", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { subjectRole: "LENDER" }));
    });

    test("a review cannot carry a client time as createdAt", async () => {
      const db = verified(ALICE);
      await assertFails(submit(db, ALICE, BOB, { createdAt: Timestamp.now() }));
      await assertFails(submit(db, ALICE, BOB, { createdAt: Timestamp.fromMillis(Date.UTC(2026, 0, 1)) }));
    });

    test("a review id must name its booking and its author", async () => {
      const db = verified(ALICE);
      await assertFails(submit(db, ALICE, BOB, {}, `b1_${BOB}`));
      await assertFails(submit(db, ALICE, BOB, {}, `b2_${ALICE}`));
      await assertFails(submit(db, ALICE, BOB, {}, "b1"));
    });

    test("a review cannot name another author than the one signed in", async () => {
      await assertFails(submit(verified(ALICE), BOB, ALICE, {}, `b1_${ALICE}`));
    });

    test("a party cannot review themselves or a stranger", async () => {
      const db = verified(ALICE);
      await assertFails(submit(db, ALICE, ALICE));
      await assertFails(submit(db, ALICE, EVE));
    });

    test("someone who is not a party cannot review either party", async () => {
      const db = verified(EVE);
      await assertFails(submit(db, EVE, BOB));
      await assertFails(submit(db, EVE, ALICE));
    });

    test("an unverified, non-EPFL or signed-out user cannot review", async () => {
      await assertFails(submit(unverified(ALICE), ALICE, BOB));
      await assertFails(submit(outsider(ALICE), ALICE, BOB));
      await assertFails(submit(signedOut(), ALICE, BOB));
    });
  });

  describe("unfinished bookings", () => {
    test("a requested booking cannot be reviewed", async () => {
      await completedBooking({ status: "REQUESTED", lenderReturnConfirmed: false });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a cancelled booking cannot be reviewed", async () => {
      await completedBooking({ status: "CANCELLED", lenderReturnConfirmed: false });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    // These end today: 7 days after the last day, the renter may review without the return (#549).
    test("a confirmed booking without the return flag cannot be reviewed", async () => {
      // Bookings confirmed before the return flag existed don't have the field at all.
      const { lenderReturnConfirmed, ...withoutFlag } = completed;
      await seed("bookings/b1", { ...withoutFlag, days: [today()] });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a confirmed booking whose return is not confirmed cannot be reviewed", async () => {
      await completedBooking({ lenderReturnConfirmed: false, days: [today()] });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a cancelled booking cannot be reviewed even with the return flag set", async () => {
      await completedBooking({ status: "CANCELLED" });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a booking that does not exist cannot be reviewed", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });
  });

  describe("after 7 days without the return", () => {
    /** Booking b1, confirmed, whose last day was [daysAgo] days ago and whose return was never confirmed. */
    const unreturnedBooking = (daysAgo, overrides = {}) =>
      completedBooking({ lenderReturnConfirmed: false, days: [today() - daysAgo], ...overrides });

    test("the renter can review when the last day was 7 days ago", async () => {
      await unreturnedBooking(7);
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
    });

    test("the renter can review when the last day was 8 days ago", async () => {
      await unreturnedBooking(8);
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
    });

    test("the renter cannot review when the last day was 6 days ago", async () => {
      await unreturnedBooking(6);
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("the renter can review a booking without the return flag after 7 days", async () => {
      // Bookings confirmed before the return flag existed don't have the field at all.
      const { lenderReturnConfirmed, ...withoutFlag } = completed;
      await seed("bookings/b1", { ...withoutFlag, days: [today() - 7] });
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
    });

    test("the lender cannot review when the last day was 30 days ago", async () => {
      await unreturnedBooking(30);
      await assertFails(submit(verified(BOB), BOB, ALICE));
    });

    test("a cancelled booking cannot be reviewed 30 days after its last day", async () => {
      await unreturnedBooking(30, { status: "CANCELLED" });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a declined booking cannot be reviewed 30 days after its last day", async () => {
      await unreturnedBooking(30, { status: "DECLINED" });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("the delay counts from the last of days that don't follow each other", async () => {
      // Stored earliest first, as FirebaseBookingRepository writes them.
      await unreturnedBooking(3, { days: [today() - 30, today() - 3] });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("a past day stored after a future one doesn't open the review early", async () => {
      // A modified client can book a past day the listing still offers after days[0] (#346).
      await unreturnedBooking(0, { days: [today() + 14, today() - 30] });
      await assertFails(submit(verified(ALICE), ALICE, BOB));
    });

    test("the renter still cannot review themselves or a stranger", async () => {
      await unreturnedBooking(7);
      const db = verified(ALICE);
      await assertFails(submit(db, ALICE, ALICE));
      await assertFails(submit(db, ALICE, EVE));
    });

    test("someone who is not a party still cannot review", async () => {
      await unreturnedBooking(7);
      await assertFails(submit(verified(EVE), EVE, BOB));
    });

    test("the renter's review still needs a rating from 1 to 5", async () => {
      await unreturnedBooking(7);
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 0 }));
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 6 }));
    });
  });

  describe("a written review", () => {
    const REVIEW = `reviews/b1_${ALICE}`;
    /** Reads the stored review with the rules turned off. */
    const stored = async () => {
      let data;
      await env.withSecurityRulesDisabled(async (context) => {
        data = (await getDoc(doc(context.firestore(), REVIEW))).data();
      });
      return data;
    };

    beforeEach(async () => {
      await completedBooking();
      await assertSucceeds(submit(verified(ALICE), ALICE, BOB));
    });

    test("a review cannot be written a second time and the first one stays", async () => {
      await assertFails(submit(verified(ALICE), ALICE, BOB, { rating: 1, comment: "Changed my mind." }));
      const data = await stored();
      assert.equal(data.rating, 4);
      assert.equal(data.comment, "Worked fine.");
    });

    test("the author cannot change the rating or the comment", async () => {
      const db = verified(ALICE);
      await assertFails(updateDoc(doc(db, REVIEW), { rating: 5 }));
      await assertFails(updateDoc(doc(db, REVIEW), { comment: "Even better." }));
    });

    test("the author cannot mark their review visible", async () => {
      await assertFails(updateDoc(doc(verified(ALICE), REVIEW), { visible: true }));
      assert.equal((await stored()).visible, undefined);
    });

    test("the author cannot set their review's subject role", async () => {
      await assertFails(updateDoc(doc(verified(ALICE), REVIEW), { subjectRole: "LENDER" }));
      assert.equal((await stored()).subjectRole, undefined);
    });

    test("the subject cannot change the rating", async () => {
      await assertFails(updateDoc(doc(verified(BOB), REVIEW), { rating: 5 }));
    });

    test("neither the author nor the subject can delete a review", async () => {
      await assertFails(deleteDoc(doc(verified(ALICE), REVIEW)));
      await assertFails(deleteDoc(doc(verified(BOB), REVIEW)));
      assert.notEqual(await stored(), undefined);
    });
  });

  // Reviews are seeded with a past createdAt, so no test waits for the 7 days to pass.
  describe("reading", () => {
    const DAY = 86_400_000;
    const ALICE_REVIEW = `reviews/b1_${ALICE}`;
    /** Seeds Alice's review of Bob, written the given number of days ago. */
    const seedAliceReview = (daysAgo = 0) =>
      seed(ALICE_REVIEW, review(ALICE, BOB, { createdAt: Timestamp.fromMillis(Date.now() - daysAgo * DAY) }));
    const seedBobReview = () => seed(`reviews/b1_${BOB}`, review(BOB, ALICE, { createdAt: Timestamp.now() }));
    /**
     * Seeds a review with the fields onReviewCreated (#611) adds, at the id the app uses. In b1
     * Alice rents from Bob, so the default role is "LENDER" for Bob and "RENTER" for Alice.
     * [visible] null leaves the field out, as on a review written before #611.
     */
    const seedReview = (
      author,
      subject,
      { visible = true, subjectRole = subject === BOB ? "LENDER" : "RENTER", daysAgo = 0, bookingId = "b1" } = {},
    ) => {
      const data = review(author, subject, {
        bookingId,
        subjectRole,
        createdAt: Timestamp.fromMillis(Date.now() - daysAgo * DAY),
      });
      if (visible !== null) data.visible = visible;
      return seed(`reviews/${bookingId}_${author}`, data);
    };
    const read = (db) => getDoc(doc(db, ALICE_REVIEW));

    test("the author can read their review right away", async () => {
      await seedAliceReview();
      await assertSucceeds(read(verified(ALICE)));
    });

    test("the author can list their reviews, as the app's authorUid query does", async () => {
      await seedAliceReview();
      const mine = query(collection(verified(ALICE), "reviews"), where("authorUid", "==", ALICE));
      const snapshot = await assertSucceeds(getDocs(mine));
      assert.deepEqual(snapshot.docs.map((d) => d.id), [`b1_${ALICE}`]);
    });

    test("the subject and a third party cannot read a review before the other side reviews", async () => {
      await seedAliceReview();
      await assertFails(read(verified(BOB)));
      await assertFails(read(verified(EVE)));
    });

    test("the subject and a third party can read a review once the other side reviewed", async () => {
      await seedAliceReview();
      await seedBobReview();
      await assertSucceeds(read(verified(BOB)));
      await assertSucceeds(read(verified(EVE)));
    });

    test("the subject and a third party can read a review 8 days after it was written", async () => {
      await seedAliceReview(8);
      await assertSucceeds(read(verified(BOB)));
      await assertSucceeds(read(verified(EVE)));
    });

    test("the subject and a third party cannot read a review 6 days after it was written", async () => {
      await seedAliceReview(6);
      await assertFails(read(verified(BOB)));
      await assertFails(read(verified(EVE)));
    });

    test("an unverified, non-EPFL or signed-out user cannot read even a visible review", async () => {
      await seedAliceReview(8);
      await seedBobReview();
      await assertFails(read(unverified(EVE)));
      await assertFails(read(outsider(EVE)));
      await assertFails(read(signedOut()));
    });

    test("the subject and a third party can read a visible review right away", async () => {
      await seedReview(ALICE, BOB);
      await assertSucceeds(read(verified(BOB)));
      await assertSucceeds(read(verified(EVE)));
    });

    test("a hidden review can be read once the other side reviewed", async () => {
      await seedReview(ALICE, BOB, { visible: false });
      await seedReview(BOB, ALICE, { visible: false });
      await assertSucceeds(read(verified(BOB)));
      await assertSucceeds(read(verified(EVE)));
    });

    test("a hidden review can be read 8 days after it was written", async () => {
      await seedReview(ALICE, BOB, { visible: false, daysAgo: 8 });
      await assertSucceeds(read(verified(BOB)));
      await assertSucceeds(read(verified(EVE)));
    });

    test("a hidden review cannot be read 6 days after it was written without the other side's", async () => {
      await seedReview(ALICE, BOB, { visible: false, daysAgo: 6 });
      await assertFails(read(verified(BOB)));
      await assertFails(read(verified(EVE)));
    });

    // The Reviews screen's query (#615). Alice rented from Bob in b1 and b2 and lent to him in b3.
    describe("listing the visible reviews about a user", () => {
      const reviews = (db) => collection(db, "reviews");
      /** The reviews about Bob as a lender, as the Reviews screen asks for them. */
      const aboutBobAsLender = (db, ...more) =>
        query(
          reviews(db),
          where("subjectUid", "==", BOB),
          where("subjectRole", "==", "LENDER"),
          where("visible", "==", true),
          ...more,
        );
      const ids = (snapshot) => snapshot.docs.map((d) => d.id);

      test("a third party gets only the visible reviews about the user in that role", async () => {
        await seedReview(ALICE, BOB);
        await seedReview(ALICE, BOB, { visible: false, bookingId: "b2" });
        await seedReview(ALICE, BOB, { subjectRole: "RENTER", bookingId: "b3" });
        await seedReview(BOB, ALICE);
        const snapshot = await assertSucceeds(getDocs(aboutBobAsLender(verified(EVE))));
        assert.deepEqual(ids(snapshot), [`b1_${ALICE}`]);
      });

      test("the app's query, newest first, passes and returns them in that order", async () => {
        await seedReview(ALICE, BOB, { daysAgo: 3 });
        await seedReview(ALICE, BOB, { daysAgo: 1, bookingId: "b2" });
        const newestFirst = aboutBobAsLender(verified(EVE), orderBy("createdAt", "desc"));
        const snapshot = await assertSucceeds(getDocs(newestFirst));
        assert.deepEqual(ids(snapshot), [`b2_${ALICE}`, `b1_${ALICE}`]);
      });

      test("the user can list the visible reviews about themselves", async () => {
        await seedReview(ALICE, BOB);
        const snapshot = await assertSucceeds(getDocs(aboutBobAsLender(verified(BOB))));
        assert.deepEqual(ids(snapshot), [`b1_${ALICE}`]);
      });

      test("a review written before the visible field existed is left out of the list", async () => {
        await seedReview(ALICE, BOB, { visible: null, daysAgo: 8 });
        const snapshot = await assertSucceeds(getDocs(aboutBobAsLender(verified(EVE))));
        assert.deepEqual(ids(snapshot), []);
      });

      test("a query about a user without the visible filter fails, even if every review is visible", async () => {
        // Rules are not filters: the query is refused for its shape, not for what it would return.
        await seedReview(ALICE, BOB);
        const aboutBob = query(reviews(verified(EVE)), where("subjectUid", "==", BOB));
        await assertFails(getDocs(aboutBob));
      });

      test("a query for the hidden reviews about a user fails", async () => {
        await seedReview(ALICE, BOB, { visible: false });
        const hidden = query(reviews(verified(EVE)), where("subjectUid", "==", BOB), where("visible", "==", false));
        await assertFails(getDocs(hidden));
      });

      test("a query for every visible review passes, as the rule's comment accepts", async () => {
        await seedReview(ALICE, BOB);
        await seedReview(BOB, ALICE, { visible: false });
        const snapshot = await assertSucceeds(getDocs(query(reviews(verified(EVE)), where("visible", "==", true))));
        assert.deepEqual(ids(snapshot), [`b1_${ALICE}`]);
      });

      test("an unverified, non-EPFL or signed-out user cannot list the visible reviews", async () => {
        await seedReview(ALICE, BOB);
        await assertFails(getDocs(aboutBobAsLender(unverified(EVE))));
        await assertFails(getDocs(aboutBobAsLender(outsider(EVE))));
        await assertFails(getDocs(aboutBobAsLender(signedOut())));
      });

      test("the author can still list their hidden reviews by author", async () => {
        await seedReview(ALICE, BOB, { visible: false });
        await seedReview(BOB, ALICE);
        const mine = query(reviews(verified(ALICE)), where("authorUid", "==", ALICE));
        const snapshot = await assertSucceeds(getDocs(mine));
        assert.deepEqual(ids(snapshot), [`b1_${ALICE}`]);
      });
    });
  });
});

describe("trustSummaries", () => {
  const SUMMARY = `trustSummaries/${ALICE}`;
  const summary = (count = 1) => ({
    asLender: { count, average: 4.5 },
    asRenter: { count: 0, average: null },
  });

  beforeEach(() => seed(SUMMARY, summary()));

  test("a verified user can read anyone's summary", async () => {
    await assertSucceeds(getDoc(doc(verified(BOB), SUMMARY)));
  });

  test("a verified user can read their own summary", async () => {
    await assertSucceeds(getDoc(doc(verified(ALICE), SUMMARY)));
  });

  test("an unverified, non-EPFL or signed-out user cannot read a summary", async () => {
    await assertFails(getDoc(doc(unverified(BOB), SUMMARY)));
    await assertFails(getDoc(doc(outsider(BOB), SUMMARY)));
    await assertFails(getDoc(doc(signedOut(), SUMMARY)));
  });

  test("a user cannot create a summary, not even their own", async () => {
    await assertFails(setDoc(doc(verified(BOB), `trustSummaries/${BOB}`), summary()));
  });

  test("a user cannot update a summary, not even their own", async () => {
    await assertFails(updateDoc(doc(verified(ALICE), SUMMARY), summary(9)));
    await assertFails(updateDoc(doc(verified(BOB), SUMMARY), summary(9)));
  });

  test("a user cannot delete a summary, not even their own", async () => {
    await assertFails(deleteDoc(doc(verified(ALICE), SUMMARY)));
    await assertFails(deleteDoc(doc(verified(BOB), SUMMARY)));
  });
});

// Bob rents Alice's listing l1.
const CONVERSATION_ID = `l1_${BOB}`;
const CONVERSATION = `conversations/${CONVERSATION_ID}`;

function newConversation(overrides = {}) {
  return {
    listingId: "l1",
    listingTitle: "Drill",
    renterUid: BOB,
    lenderUid: ALICE,
    participants: [BOB, ALICE],
    lastMessageAt: serverTimestamp(),
    lastMessageId: "m1",
    // What Bob's newMessage writes: its text, its sender, and only the sender's read time.
    lastMessageText: "Is it available on Saturday?",
    lastMessageSenderUid: BOB,
    lastReadAt: { [BOB]: serverTimestamp() },
    ...overrides,
  };
}

function newMessage(senderUid, overrides = {}) {
  return {
    senderUid,
    text: "Is it available on Saturday?",
    sentAt: serverTimestamp(),
    ...overrides,
  };
}

/**
 * Commits what sending a message writes: a merge on the conversation, which creates it or only
 * updates it and names the new message, copies its text and sender and marks it read for the
 * sender, and that message, in one batch. `message` overrides fields of newMessage, or is a
 * function of the new message's id that returns the whole message (see photoMessage).
 */
function sendMessage(db, senderUid, { id = CONVERSATION_ID, conversation = {}, message = {} } = {}) {
  const messageRef = doc(collection(db, `conversations/${id}/messages`));
  const sent =
    typeof message === "function" ? message(messageRef.id) : newMessage(senderUid, message);
  const batch = writeBatch(db);
  batch.set(
    doc(db, `conversations/${id}`),
    newConversation({
      lastMessageId: messageRef.id,
      // A photo-only message has no text, and its preview is ''.
      lastMessageText: sent.text ?? "",
      lastMessageSenderUid: senderUid,
      lastReadAt: { [senderUid]: serverTimestamp() },
      ...conversation,
    }),
    { merge: true },
  );
  batch.set(messageRef, sent);
  return batch.commit();
}

/** Where storage.rules keeps the photo of a message. */
const photoPath = (conversationId, messageId) => `conversations/${conversationId}/${messageId}.jpg`;

/**
 * A photo message for sendMessage: no text unless it has a caption, and by default the photo at
 * the message's own path in Bob's conversation, still being uploaded. `imagePath` maps the message
 * id to the stored path.
 */
function photoMessage(
  senderUid,
  { caption, imagePath = (messageId) => photoPath(CONVERSATION_ID, messageId), extra = {} } = {},
) {
  return (messageId) => ({
    senderUid,
    sentAt: serverTimestamp(),
    imagePath: imagePath(messageId),
    photoPending: true,
    ...(caption === undefined ? {} : { text: caption }),
    ...extra,
  });
}

/** Seeds Alice's listing and a conversation Bob started earlier, with its message m1. */
async function seedConversation(listing = itemListing()) {
  if (listing) await seed("listings/l1", listing);
  await seed(
    CONVERSATION,
    newConversation({
      lastMessageAt: new Date(0),
      lastMessageText: "Hi",
      lastReadAt: { [BOB]: new Date(0) },
    }),
  );
  await seed(`${CONVERSATION}/messages/m1`, { senderUid: BOB, text: "Hi", sentAt: new Date(0) });
}

/** Commits what opening a conversation writes: only the reader's own read time, at server time. */
function markRead(db, uid, { at = serverTimestamp(), extra = {} } = {}) {
  const others = Object.entries(extra).flat();
  return updateDoc(doc(db, CONVERSATION), new FieldPath("lastReadAt", uid), at, ...others);
}

describe("conversations", () => {
  test("a verified renter starts a conversation with their first message", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(sendMessage(verified(BOB), BOB));
  });

  test("an unverified, non-EPFL or signed-out user cannot start a conversation", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(sendMessage(unverified(BOB), BOB));
    await assertFails(sendMessage(outsider(BOB), BOB));
    await assertFails(sendMessage(signedOut(), BOB));
  });

  test("only the renter can start a conversation", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(sendMessage(verified(ALICE), ALICE));
    await assertFails(sendMessage(verified(EVE), EVE));
  });

  test("an owner cannot message their own listing", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      sendMessage(verified(ALICE), ALICE, {
        id: `l1_${ALICE}`,
        conversation: { renterUid: ALICE, participants: [ALICE, ALICE] },
      }),
    );
  });

  test("the id is the listing and the renter", async () => {
    await seed("listings/l1", itemListing());
    await seed("listings/l2", itemListing());
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { id: `l2_${BOB}` }));
    await assertFails(sendMessage(db, BOB, { id: `l1_${EVE}` }));
    await assertFails(sendMessage(db, BOB, { id: "l1" }));
    await assertFails(sendMessage(db, BOB, { id: `${BOB}_l1` }));
  });

  // The renter is read from the id, so a listing id with '_' would make it ambiguous.
  test("a conversation id holds exactly one underscore", async () => {
    const listingId = `x_${BOB}`;
    await seed(`listings/${listingId}`, itemListing());
    await assertFails(
      sendMessage(verified(BOB), BOB, { id: `${listingId}_${BOB}`, conversation: { listingId } }),
    );
  });

  test("the lender is the listing's owner and the participants are renter and lender", async () => {
    await seed("listings/l1", itemListing());
    const db = verified(BOB);
    await assertFails(
      sendMessage(db, BOB, { conversation: { lenderUid: EVE, participants: [BOB, EVE] } }),
    );
    await assertFails(sendMessage(db, BOB, { conversation: { participants: [ALICE, BOB] } }));
    await assertFails(sendMessage(db, BOB, { conversation: { participants: [BOB, ALICE, EVE] } }));
    await assertFails(sendMessage(db, BOB, { conversation: { renterUid: EVE } }));
  });

  test("a conversation holds only its fields", async () => {
    await seed("listings/l1", itemListing());
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { conversation: { createdAt: serverTimestamp() } }));
    const { listingTitle, ...withoutTitle } = newConversation();
    const batch = writeBatch(db);
    batch.set(doc(db, CONVERSATION), withoutTitle);
    batch.set(doc(db, `${CONVERSATION}/messages/m1`), newMessage(BOB));
    await assertFails(batch.commit());
  });

  test("a conversation needs a listing that exists and is not paused", async () => {
    await assertFails(sendMessage(verified(BOB), BOB));
    await seed("listings/l1", itemListing({ paused: true }));
    await assertFails(sendMessage(verified(BOB), BOB));
  });

  test("the conversation shows the listing's own title", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      sendMessage(verified(BOB), BOB, { conversation: { listingTitle: "Free drill" } }),
    );
  });

  test("both participants can reply in an existing conversation", async () => {
    await seedConversation();
    await assertSucceeds(sendMessage(verified(BOB), BOB));
    await assertSucceeds(sendMessage(verified(ALICE), ALICE));
  });

  test("an unverified participant cannot reply", async () => {
    await seedConversation();
    await assertFails(sendMessage(unverified(BOB), BOB));
    await assertFails(sendMessage(unverified(ALICE), ALICE));
  });

  test("a paused listing still accepts messages in an existing conversation", async () => {
    await seedConversation(itemListing({ paused: true }));
    await assertSucceeds(sendMessage(verified(BOB), BOB));
    await assertSucceeds(sendMessage(verified(ALICE), ALICE));
  });

  test("a deleted listing accepts no more messages", async () => {
    await seedConversation(null);
    await assertFails(sendMessage(verified(BOB), BOB));
    await assertFails(sendMessage(verified(ALICE), ALICE));
  });

  // Clients choose listing ids, so someone else can re-create a deleted listing under its id.
  test("a listing re-created by another user does not revive the conversation", async () => {
    for (const owner of [BOB, EVE]) {
      await env.clearFirestore();
      await seedConversation(null);
      await seed("listings/l1", itemListing({ ownerUid: owner, title: "Re-listed drill" }));
      const title = { listingTitle: "Re-listed drill" };
      await assertFails(sendMessage(verified(BOB), BOB));
      await assertFails(sendMessage(verified(BOB), BOB, { conversation: title }));
      await assertFails(sendMessage(verified(ALICE), ALICE));
    }
  });

  test("a conversation cannot be created without its first message", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(setDoc(doc(verified(BOB), CONVERSATION), newConversation()));
  });

  test("a renter cannot create a conversation for another renter", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      sendMessage(verified(BOB), BOB, {
        conversation: { renterUid: EVE, participants: [EVE, ALICE] },
      }),
    );
  });

  test("an owner cannot open a conversation in another renter's name", async () => {
    await seed("listings/l1", itemListing({ ownerUid: BOB }));
    await assertFails(
      sendMessage(verified(BOB), BOB, {
        conversation: { renterUid: EVE, lenderUid: BOB, participants: [EVE, BOB] },
      }),
    );
  });

  test("a conversation cannot be created with a client time", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      sendMessage(verified(BOB), BOB, {
        conversation: { lastMessageAt: new Date(Date.now() + 86_400_000) },
      }),
    );
  });

  test("a conversation cannot be bumped without a message", async () => {
    await seedConversation();
    const ref = doc(verified(BOB), CONVERSATION);
    const at = serverTimestamp();
    await assertFails(updateDoc(ref, { lastMessageAt: at }));
    // m1 exists but was sent earlier; m9 is not written by this request.
    await assertFails(updateDoc(ref, { lastMessageAt: at, lastMessageId: "m1" }));
    await assertFails(updateDoc(ref, { lastMessageAt: at, lastMessageId: "m9" }));
  });

  test("a reply names its own message", async () => {
    await seedConversation();
    await assertFails(sendMessage(verified(BOB), BOB, { conversation: { lastMessageId: "m1" } }));
    await assertFails(sendMessage(verified(BOB), BOB, { conversation: { lastMessageId: "m9" } }));
  });

  test("a batch writes only the message the conversation names", async () => {
    await seedConversation();
    const db = verified(BOB);
    const batch = writeBatch(db);
    batch.set(doc(db, CONVERSATION), newConversation({ lastMessageId: "m2" }), { merge: true });
    batch.set(doc(db, `${CONVERSATION}/messages/m2`), newMessage(BOB));
    batch.set(doc(db, `${CONVERSATION}/messages/m3`), newMessage(BOB));
    await assertFails(batch.commit());
  });

  test("a reply can refresh the title to the listing's current one", async () => {
    await seedConversation(itemListing({ title: "Hammer drill" }));
    await assertSucceeds(
      sendMessage(verified(ALICE), ALICE, { conversation: { listingTitle: "Hammer drill" } }),
    );
  });

  test("a reply can keep the title it had", async () => {
    await seedConversation(itemListing({ title: "Hammer drill" }));
    await assertSucceeds(sendMessage(verified(BOB), BOB));
  });

  test("a reply that leaves out the title keeps the stored one", async () => {
    await seedConversation(itemListing({ title: "Hammer drill" }));
    const db = verified(BOB);
    const messageRef = doc(collection(db, `${CONVERSATION}/messages`));
    const { listingTitle, ...withoutTitle } = newConversation({ lastMessageId: messageRef.id });
    const batch = writeBatch(db);
    batch.set(doc(db, CONVERSATION), withoutTitle, { merge: true });
    batch.set(messageRef, newMessage(BOB));
    await assertSucceeds(batch.commit());
  });

  test("a reply cannot set a title the listing does not have", async () => {
    await seedConversation();
    await assertFails(
      sendMessage(verified(BOB), BOB, { conversation: { listingTitle: "Free drill" } }),
    );
  });

  test("a reply can change only lastMessageAt, lastMessageId and the title", async () => {
    await seedConversation();
    await seed("listings/l2", itemListing());
    const db = verified(BOB);
    const reply = (conversation) => sendMessage(db, BOB, { conversation });
    await assertSucceeds(reply({}));
    await assertFails(reply({ lenderUid: EVE }));
    await assertFails(reply({ renterUid: EVE }));
    await assertFails(reply({ participants: [BOB, EVE] }));
    await assertFails(reply({ listingId: "l2" }));
    await assertFails(reply({ createdAt: serverTimestamp() }));
  });

  test("a reply moves lastMessageAt to the server time", async () => {
    await seedConversation();
    await assertFails(
      sendMessage(verified(BOB), BOB, { conversation: { lastMessageAt: new Date() } }),
    );
  });

  test("a non-participant cannot update a conversation", async () => {
    await seedConversation();
    await assertFails(sendMessage(verified(EVE), EVE));
  });

  test("only verified participants can read a conversation", async () => {
    await seedConversation();
    await assertSucceeds(getDoc(doc(verified(BOB), CONVERSATION)));
    await assertSucceeds(getDoc(doc(verified(ALICE), CONVERSATION)));
    await assertFails(getDoc(doc(verified(EVE), CONVERSATION)));
    await assertFails(getDoc(doc(unverified(BOB), CONVERSATION)));
    await assertFails(getDoc(doc(outsider(BOB), CONVERSATION)));
    await assertFails(getDoc(doc(signedOut(), CONVERSATION)));
  });

  test("the renter can open their conversation before it exists", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(getDoc(doc(verified(BOB), CONVERSATION)));
    await assertSucceeds(getDocs(collection(verified(BOB), `${CONVERSATION}/messages`)));
    await assertFails(getDoc(doc(verified(EVE), CONVERSATION)));
    await assertFails(getDocs(collection(verified(EVE), `${CONVERSATION}/messages`)));
    await assertFails(getDoc(doc(unverified(BOB), CONVERSATION)));
  });

  test("a participant can list only their own conversations", async () => {
    await seedConversation();
    const mine = (db, uid) =>
      getDocs(
        query(
          collection(db, "conversations"),
          where("participants", "array-contains", uid),
          orderBy("lastMessageAt", "desc"),
        ),
      );
    await assertSucceeds(mine(verified(BOB), BOB));
    await assertSucceeds(mine(verified(ALICE), ALICE));
    await assertFails(mine(verified(EVE), BOB));
    await assertFails(mine(unverified(BOB), BOB));
    await assertFails(getDocs(collection(verified(BOB), "conversations")));
  });

  test("a conversation cannot be deleted", async () => {
    await seedConversation();
    await assertFails(deleteDoc(doc(verified(BOB), CONVERSATION)));
    await assertFails(deleteDoc(doc(verified(ALICE), CONVERSATION)));
  });

  test("a first message stores its text and sender and marks it read for the sender", async () => {
    await seed("listings/l1", itemListing());
    await assertSucceeds(sendMessage(verified(BOB), BOB, { message: { text: "Still free?" } }));
    const stored = (await getDoc(doc(verified(BOB), CONVERSATION))).data();
    assert.equal(stored.lastMessageText, "Still free?");
    assert.equal(stored.lastMessageSenderUid, BOB);
    assert.deepEqual(Object.keys(stored.lastReadAt), [BOB]);
  });

  test("a reply stores its text and sender and keeps the other participant's read time", async () => {
    await seedConversation();
    await assertSucceeds(sendMessage(verified(ALICE), ALICE, { message: { text: "Yes, it is" } }));
    const stored = (await getDoc(doc(verified(ALICE), CONVERSATION))).data();
    assert.equal(stored.lastMessageText, "Yes, it is");
    assert.equal(stored.lastMessageSenderUid, ALICE);
    assert.deepEqual(Object.keys(stored.lastReadAt).sort(), [ALICE, BOB].sort());
    assert.equal(stored.lastReadAt[BOB].toMillis(), 0);
  });

  test("a reply in a conversation stored before previews adds the fields", async () => {
    await seed("listings/l1", itemListing());
    const { lastMessageText, lastMessageSenderUid, lastReadAt, ...old } = newConversation({
      lastMessageAt: new Date(0),
    });
    await seed(CONVERSATION, old);
    await assertSucceeds(sendMessage(verified(ALICE), ALICE));
  });

  test("a message must store its own text as the preview", async () => {
    const wrongText = { conversation: { lastMessageText: "Something else" } };
    await seed("listings/l1", itemListing());
    await assertFails(sendMessage(verified(BOB), BOB, wrongText));
    await seedConversation();
    await assertFails(sendMessage(verified(ALICE), ALICE, wrongText));
  });

  test("a photo without text stores an empty preview", async () => {
    await seedConversation();
    await assertSucceeds(sendMessage(verified(BOB), BOB, { message: photoMessage(BOB) }));
    await assertSucceeds(sendMessage(verified(ALICE), ALICE, { message: photoMessage(ALICE) }));
    const stored = (await getDoc(doc(verified(BOB), CONVERSATION))).data();
    assert.equal(stored.lastMessageText, "");
    assert.equal(stored.lastMessageSenderUid, ALICE);
  });

  test("a photo without text cannot store a preview", async () => {
    await seedConversation();
    const db = verified(BOB);
    for (const lastMessageText of ["Photo", " ", "Is it available on Saturday?"]) {
      await assertFails(
        sendMessage(db, BOB, { message: photoMessage(BOB), conversation: { lastMessageText } }),
      );
    }
  });

  test("a photo with a caption stores the caption as the preview", async () => {
    await seedConversation();
    const db = verified(BOB);
    const message = photoMessage(BOB, { caption: "The drill bits" });
    await assertFails(sendMessage(db, BOB, { message, conversation: { lastMessageText: "" } }));
    await assertSucceeds(sendMessage(db, BOB, { message }));
    const stored = (await getDoc(doc(db, CONVERSATION))).data();
    assert.equal(stored.lastMessageText, "The drill bits");
  });

  test("a text message cannot store the empty preview of a photo", async () => {
    await seedConversation();
    await assertFails(sendMessage(verified(BOB), BOB, { conversation: { lastMessageText: "" } }));
  });

  test("a message must store its sender as the last sender", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      sendMessage(verified(BOB), BOB, { conversation: { lastMessageSenderUid: ALICE } }),
    );
    await seedConversation();
    await assertFails(
      sendMessage(verified(ALICE), ALICE, { conversation: { lastMessageSenderUid: BOB } }),
    );
  });

  test("a message cannot set the other participant's read time", async () => {
    const both = { lastReadAt: { [BOB]: serverTimestamp(), [ALICE]: serverTimestamp() } };
    await seed("listings/l1", itemListing());
    await assertFails(sendMessage(verified(BOB), BOB, { conversation: both }));
    const otherOnly = { lastReadAt: { [ALICE]: serverTimestamp() } };
    await assertFails(sendMessage(verified(BOB), BOB, { conversation: otherOnly }));
    await seedConversation();
    await assertFails(sendMessage(verified(ALICE), ALICE, { conversation: both }));
  });

  test("a message marks it read for the sender at the server time", async () => {
    const clientTime = { conversation: { lastReadAt: { [BOB]: new Date() } } };
    await seed("listings/l1", itemListing());
    await assertFails(sendMessage(verified(BOB), BOB, clientTime));
    await seedConversation();
    await assertFails(sendMessage(verified(BOB), BOB, clientTime));
  });

  test("the renter and the lender can mark a conversation read", async () => {
    await seedConversation();
    await assertSucceeds(markRead(verified(BOB), BOB));
    await assertSucceeds(markRead(verified(ALICE), ALICE));
    const stored = (await getDoc(doc(verified(BOB), CONVERSATION))).data();
    assert.deepEqual(Object.keys(stored.lastReadAt).sort(), [ALICE, BOB].sort());
  });

  test("a conversation stored before read times can be marked read", async () => {
    await seed("listings/l1", itemListing());
    const { lastMessageText, lastMessageSenderUid, lastReadAt, ...old } = newConversation({
      lastMessageAt: new Date(0),
    });
    await seed(CONVERSATION, old);
    await assertSucceeds(markRead(verified(ALICE), ALICE));
    const stored = (await getDoc(doc(verified(ALICE), CONVERSATION))).data();
    assert.deepEqual(Object.keys(stored.lastReadAt), [ALICE]);
  });

  test("a conversation can be marked read on a paused or deleted listing", async () => {
    await seedConversation(itemListing({ paused: true }));
    await assertSucceeds(markRead(verified(ALICE), ALICE));
    await env.clearFirestore();
    await seedConversation(null);
    await assertSucceeds(markRead(verified(BOB), BOB));
  });

  test("only a verified participant can mark a conversation read", async () => {
    await seedConversation();
    await assertFails(markRead(verified(EVE), EVE));
    await assertFails(markRead(unverified(BOB), BOB));
    await assertFails(markRead(unverified(ALICE), ALICE));
  });

  test("a participant cannot mark a conversation read for the other one", async () => {
    await seedConversation();
    await assertFails(markRead(verified(BOB), ALICE));
    await assertFails(markRead(verified(ALICE), BOB));
  });

  test("a conversation is marked read at the server time", async () => {
    await seedConversation();
    await assertFails(markRead(verified(ALICE), ALICE, { at: new Date() }));
    await assertFails(markRead(verified(ALICE), ALICE, { at: new Date(0) }));
  });

  test("marking a conversation read changes nothing else", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertFails(markRead(db, BOB, { extra: { lastMessageText: "Edited" } }));
    await assertFails(markRead(db, BOB, { extra: { lastMessageSenderUid: ALICE } }));
    await assertFails(markRead(db, BOB, { extra: { lastMessageAt: serverTimestamp() } }));
    await assertFails(markRead(db, BOB, { extra: { listingTitle: "Free drill" } }));
  });
});

describe("messages", () => {
  test("a renter cannot start a conversation with a lender who blocked them (#642)", async () => {
    await seed("listings/l1", itemListing());
    await block(ALICE, BOB);
    await assertFails(sendMessage(verified(BOB), BOB));
  });

  test("a renter cannot start a conversation with a lender they blocked (#642)", async () => {
    await seed("listings/l1", itemListing());
    await block(BOB, ALICE);
    await assertFails(sendMessage(verified(BOB), BOB));
  });

  test("someone else's block doesn't stop a conversation (#642)", async () => {
    await seed("listings/l1", itemListing());
    await block(EVE, BOB);
    await assertSucceeds(sendMessage(verified(BOB), BOB));
  });

  test("neither user can message the other once either blocked (#642)", async () => {
    await seedConversation();
    await block(ALICE, BOB);
    await assertFails(sendMessage(verified(BOB), BOB));
    await assertFails(sendMessage(verified(ALICE), ALICE));
    await assertFails(sendMessage(verified(BOB), BOB, { message: photoMessage(BOB) }));
  });

  test("unblocking lets the two message again (#642)", async () => {
    await seedConversation();
    await block(BOB, ALICE);
    await assertFails(sendMessage(verified(ALICE), ALICE));
    await assertSucceeds(deleteDoc(doc(verified(BOB), `users/${BOB}/blocked/${ALICE}`)));
    await assertSucceeds(sendMessage(verified(ALICE), ALICE));
  });

  test("a blocked conversation can still be read and marked read (#642)", async () => {
    await seedConversation();
    await block(ALICE, BOB);
    await assertSucceeds(getDoc(doc(verified(BOB), CONVERSATION)));
    await assertSucceeds(getDocs(collection(verified(ALICE), `${CONVERSATION}/messages`)));
    await assertSucceeds(markRead(verified(BOB), BOB));
    await assertSucceeds(markRead(verified(ALICE), ALICE));
  });

  test("a message needs the conversation update in the same batch", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertFails(
      setDoc(doc(db, `${CONVERSATION}/messages/m2`), {
        senderUid: BOB,
        text: "Hi",
        sentAt: serverTimestamp(),
      }),
    );
  });

  test("a first message needs the conversation it creates", async () => {
    await seed("listings/l1", itemListing());
    await assertFails(
      setDoc(doc(verified(BOB), `${CONVERSATION}/messages/m1`), {
        senderUid: BOB,
        text: "Hi",
        sentAt: serverTimestamp(),
      }),
    );
  });

  test("a non-participant cannot write a message", async () => {
    await seedConversation();
    await assertFails(
      setDoc(doc(verified(EVE), `${CONVERSATION}/messages/m2`), {
        senderUid: EVE,
        text: "Hi",
        sentAt: serverTimestamp(),
      }),
    );
  });

  test("a message is sent by the caller at the server time", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { message: { senderUid: ALICE } }));
    await assertFails(sendMessage(db, BOB, { message: { sentAt: new Date() } }));
  });

  test("a message holds only its fields", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { message: { imageUrl: "https://example.com/0.jpg" } }));
    const batch = writeBatch(db);
    batch.set(doc(db, CONVERSATION), newConversation({ lastMessageId: "m2" }), { merge: true });
    batch.set(doc(db, `${CONVERSATION}/messages/m2`), { senderUid: BOB, text: "Hi" });
    await assertFails(batch.commit());
  });

  test("a message can have surrounding whitespace", async () => {
    await seedConversation();
    await assertSucceeds(sendMessage(verified(BOB), BOB, { message: { text: "  Hi there \n" } }));
  });

  test("a message cannot be empty or blank", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { message: { text: "" } }));
    await assertFails(sendMessage(db, BOB, { message: { text: "   \n\t " } }));
  });

  test("a message is text of 1 to 1000 characters once trimmed", async () => {
    await seedConversation();
    const db = verified(BOB);
    const long = "x".repeat(1000);
    await assertSucceeds(sendMessage(db, BOB, { message: { text: "x" } }));
    await assertSucceeds(sendMessage(db, BOB, { message: { text: long } }));
    await assertSucceeds(sendMessage(db, BOB, { message: { text: `  ${long}\n` } }));
    await assertFails(sendMessage(db, BOB, { message: { text: `${long}x` } }));
    await assertFails(sendMessage(db, BOB, { message: { text: 42 } }));
  });

  test("a message's length counts UTF-16 units, so an emoji counts as 2", async () => {
    await seedConversation();
    const db = verified(BOB);
    await assertSucceeds(sendMessage(db, BOB, { message: { text: "\u{1F600}".repeat(500) } }));
    await assertFails(sendMessage(db, BOB, { message: { text: "\u{1F600}".repeat(501) } }));
  });

  test("a message's untrimmed text is at most 2000 characters", async () => {
    await seedConversation();
    const db = verified(BOB);
    const long = "x".repeat(1000);
    const padding = " ".repeat(600);
    await assertSucceeds(sendMessage(db, BOB, { message: { text: ` ${long} ` } }));
    await assertFails(sendMessage(db, BOB, { message: { text: `${padding}${long}${padding}` } }));
  });

  test("only verified participants can read messages", async () => {
    await seedConversation();
    const messages = (db) => getDocs(query(collection(db, `${CONVERSATION}/messages`), orderBy("sentAt")));
    await assertSucceeds(messages(verified(BOB)));
    await assertSucceeds(messages(verified(ALICE)));
    await assertSucceeds(getDoc(doc(verified(ALICE), `${CONVERSATION}/messages/m1`)));
    await assertFails(messages(verified(EVE)));
    await assertFails(getDoc(doc(verified(EVE), `${CONVERSATION}/messages/m1`)));
    await assertFails(messages(unverified(BOB)));
    await assertFails(messages(signedOut()));
  });

  test("a message cannot be edited or deleted", async () => {
    await seedConversation();
    const ref = doc(verified(BOB), `${CONVERSATION}/messages/m1`);
    await assertFails(updateDoc(ref, { text: "Edited" }));
    await assertFails(deleteDoc(ref));
  });
});

describe("photo messages", () => {
  test("the renter and the lender can send a photo without text", async () => {
    await seedConversation();
    await assertSucceeds(sendMessage(verified(BOB), BOB, { message: photoMessage(BOB) }));
    await assertSucceeds(sendMessage(verified(ALICE), ALICE, { message: photoMessage(ALICE) }));
  });

  // The app sends a text first; a photo, even with a caption, comes after.
  test("a photo cannot open a conversation", async () => {
    await seed("listings/l1", itemListing());
    const db = verified(BOB);
    await assertFails(sendMessage(db, BOB, { message: photoMessage(BOB) }));
    const captioned = photoMessage(BOB, { caption: "Is it available on Saturday?" });
    await assertFails(sendMessage(db, BOB, { message: captioned }));
    await assertSucceeds(sendMessage(db, BOB));
  });

  test("a photo can have a caption", async () => {
    await seedConversation();
    const message = photoMessage(BOB, { caption: "  The drill bits \n" });
    await assertSucceeds(sendMessage(verified(BOB), BOB, { message }));
  });

  test("a caption follows the text rules", async () => {
    await seedConversation();
    const db = verified(BOB);
    const long = "x".repeat(1000);
    await assertSucceeds(sendMessage(db, BOB, { message: photoMessage(BOB, { caption: long }) }));
    for (const caption of ["", "   \n\t ", `${long}x`, 42]) {
      await assertFails(sendMessage(db, BOB, { message: photoMessage(BOB, { caption }) }));
    }
  });

  test("a message needs a text or a photo", async () => {
    await seedConversation();
    const nothing = () => ({ senderUid: BOB, sentAt: serverTimestamp() });
    await assertFails(sendMessage(verified(BOB), BOB, { message: nothing }));
  });

  test("a photo is stored at its own conversation and message id", async () => {
    await seedConversation();
    const db = verified(BOB);
    const wrongPaths = [
      (messageId) => photoPath(`l2_${BOB}`, messageId),
      () => photoPath(CONVERSATION_ID, "m1"),
      (messageId) => `conversations/${CONVERSATION_ID}/${messageId}.png`,
      (messageId) => `conversations/${CONVERSATION_ID}/${messageId}`,
      (messageId) => `/${photoPath(CONVERSATION_ID, messageId)}`,
    ];
    for (const imagePath of wrongPaths) {
      await assertFails(sendMessage(db, BOB, { message: photoMessage(BOB, { imagePath }) }));
    }
  });

  test("a photo path is a string", async () => {
    await seedConversation();
    const db = verified(BOB);
    for (const path of [42, null, [CONVERSATION_ID]]) {
      const message = photoMessage(BOB, { imagePath: () => path });
      await assertFails(sendMessage(db, BOB, { message }));
    }
  });

  test("a photo message holds only its fields", async () => {
    await seedConversation();
    const message = photoMessage(BOB, { extra: { imageUrl: "https://example.com/0.jpg" } });
    await assertFails(sendMessage(verified(BOB), BOB, { message }));
  });

  test("a photo message cannot be edited or deleted", async () => {
    await seedConversation();
    const path = `${CONVERSATION}/messages/m2`;
    const imagePath = photoPath(CONVERSATION_ID, "m2");
    await seed(path, { senderUid: BOB, imagePath, sentAt: new Date(0) });
    const ref = doc(verified(BOB), path);
    await assertFails(updateDoc(ref, { imagePath: photoPath(CONVERSATION_ID, "m3") }));
    await assertFails(updateDoc(ref, { text: "Caption" }));
    await assertFails(deleteDoc(ref));
  });

  test("a photo message is sent with its photo pending", async () => {
    await seedConversation();
    const db = verified(BOB);
    for (const photoPending of [false, "true", null]) {
      const message = photoMessage(BOB, { extra: { photoPending } });
      await assertFails(sendMessage(db, BOB, { message }));
    }
    const withoutPending = (messageId) => {
      const { photoPending, ...message } = photoMessage(BOB)(messageId);
      return message;
    };
    await assertFails(sendMessage(db, BOB, { message: withoutPending }));
  });

  test("a text message has no pending photo", async () => {
    await seedConversation();
    for (const photoPending of [true, false]) {
      await assertFails(sendMessage(verified(BOB), BOB, { message: { photoPending } }));
    }
  });
});

describe("pending photos", () => {
  const PATH = `${CONVERSATION}/messages/m2`;

  /** Seeds Bob's photo message m2, sent earlier, with its photo still pending unless told so. */
  async function seedPhotoMessage(fields = { photoPending: true }) {
    await seedConversation();
    await seed(PATH, {
      senderUid: BOB,
      imagePath: photoPath(CONVERSATION_ID, "m2"),
      sentAt: new Date(0),
      ...fields,
    });
  }

  test("the sender can mark their photo uploaded", async () => {
    await seedPhotoMessage();
    await assertSucceeds(updateDoc(doc(verified(BOB), PATH), { photoPending: false }));
  });

  test("a photo sent before a block can still be marked uploaded or removed (#642)", async () => {
    await seedPhotoMessage();
    await block(ALICE, BOB);
    await assertSucceeds(updateDoc(doc(verified(BOB), PATH), { photoPending: false }));
    await seed(PATH, { senderUid: BOB, imagePath: photoPath(CONVERSATION_ID, "m2"), sentAt: new Date(0), photoPending: true });
    await assertSucceeds(deleteDoc(doc(verified(BOB), PATH)));
  });

  test("a photo with a caption can be marked uploaded", async () => {
    await seedPhotoMessage({ photoPending: true, text: "The drill bits" });
    await assertSucceeds(updateDoc(doc(verified(BOB), PATH), { photoPending: false }));
  });

  test("only the sender can mark their photo uploaded", async () => {
    await seedPhotoMessage();
    await assertFails(updateDoc(doc(verified(ALICE), PATH), { photoPending: false }));
    await assertFails(updateDoc(doc(verified(EVE), PATH), { photoPending: false }));
    await assertFails(updateDoc(doc(unverified(BOB), PATH), { photoPending: false }));
  });

  test("a photo is marked uploaded only once", async () => {
    await seedPhotoMessage({ photoPending: false });
    const ref = doc(verified(BOB), PATH);
    await assertFails(updateDoc(ref, { photoPending: true }));
    await assertFails(updateDoc(ref, { photoPending: false, text: "Caption" }));
  });

  test("a photo sent before photoPending existed cannot be marked", async () => {
    await seedPhotoMessage({});
    await assertFails(updateDoc(doc(verified(BOB), PATH), { photoPending: false }));
  });

  test("marking a photo uploaded changes nothing else", async () => {
    await seedPhotoMessage();
    const ref = doc(verified(BOB), PATH);
    await assertFails(updateDoc(ref, { photoPending: false, text: "Caption" }));
    await assertFails(
      updateDoc(ref, { photoPending: false, imagePath: photoPath(CONVERSATION_ID, "m3") }),
    );
    await assertFails(updateDoc(ref, { photoPending: false, sentAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { photoPending: "false" }));
    await assertFails(updateDoc(ref, { photoPending: deleteField() }));
  });

  test("the sender can delete their message while its photo is pending", async () => {
    await seedPhotoMessage();
    await assertSucceeds(deleteDoc(doc(verified(BOB), PATH)));
  });

  test("a pending photo with a caption can be deleted", async () => {
    await seedPhotoMessage({ photoPending: true, text: "The drill bits" });
    await assertSucceeds(deleteDoc(doc(verified(BOB), PATH)));
  });

  test("only the sender can delete their pending photo message", async () => {
    await seedPhotoMessage();
    await assertFails(deleteDoc(doc(verified(ALICE), PATH)));
    await assertFails(deleteDoc(doc(verified(EVE), PATH)));
    await assertFails(deleteDoc(doc(unverified(BOB), PATH)));
    await assertFails(deleteDoc(doc(signedOut(), PATH)));
  });

  test("a photo message cannot be deleted once its photo is uploaded", async () => {
    await seedPhotoMessage({ photoPending: false });
    await assertFails(deleteDoc(doc(verified(BOB), PATH)));
  });

  test("a photo sent before photoPending existed cannot be deleted", async () => {
    await seedPhotoMessage({});
    await assertFails(deleteDoc(doc(verified(BOB), PATH)));
  });

  // The app's Remove also deletes a message that was never written; the rules refuse it.
  test("a missing message cannot be deleted", async () => {
    await seedConversation();
    await assertFails(deleteDoc(doc(verified(BOB), `${CONVERSATION}/messages/m9`)));
  });
});

describe("reports (#643)", () => {
  /** What the app writes when Bob reports Alice, with no details or context. */
  const report = (overrides = {}) => ({
    reporterUid: BOB,
    reportedUid: ALICE,
    reason: "SPAM",
    createdAt: serverTimestamp(),
    status: "OPEN",
    ...overrides,
  });
  /** Files a report as [db]'s user, under a new id. */
  const file = (db, data) => setDoc(doc(collection(db, "reports")), data);
  /** assertFails, naming the [label] case when the report was accepted. */
  const refused = (label, write) =>
    assertFails(write).catch((error) => {
      throw new Error(`${label}: ${error.message}`);
    });

  beforeEach(async () => {
    await seedUser(ALICE, "alice");
    await seedUser(BOB, "bob");
  });

  test("a verified user can report another user, for each reason", async () => {
    for (const reason of ["SPAM", "HARASSMENT", "SCAM", "INAPPROPRIATE"]) {
      await assertSucceeds(file(verified(BOB), report({ reason })));
    }
    await assertSucceeds(file(verified(BOB), report({ reason: "OTHER", details: "Asked for my password" })));
  });

  test("an unverified, non-EPFL or signed-out user cannot report", async () => {
    await assertFails(file(unverified(BOB), report()));
    await assertFails(file(outsider(BOB), report()));
    await assertFails(file(signedOut(), report()));
  });

  test("the same user can be reported again", async () => {
    await assertSucceeds(file(verified(BOB), report()));
    await assertSucceeds(file(verified(BOB), report({ reason: "SCAM" })));
  });

  test("the reporter is the caller, and reports someone else who exists", async () => {
    await refused("for someone else", file(verified(EVE), report()));
    await refused("themselves", file(verified(BOB), report({ reportedUid: BOB })));
    await refused("a user who doesn't exist", file(verified(BOB), report({ reportedUid: EVE })));
    await refused("a uid that isn't a string", file(verified(BOB), report({ reportedUid: 42 })));
  });

  test("the reason is one of the app's", async () => {
    await refused("an unknown reason", file(verified(BOB), report({ reason: "RUDE" })));
    await refused("a lower-case reason", file(verified(BOB), report({ reason: "spam" })));
  });

  test("OTHER needs details", async () => {
    await refused("OTHER without details", file(verified(BOB), report({ reason: "OTHER" })));
  });

  test("details are optional, and from 1 to 1000 characters once trimmed", async () => {
    const db = verified(BOB);
    await assertSucceeds(file(db, report({ details: "x".repeat(1000) })));
    await assertSucceeds(file(db, report({ details: `  ${"x".repeat(1000)}\n` })));
    await refused("1001 characters", file(db, report({ details: "x".repeat(1001) })));
    await refused("only whitespace", file(db, report({ details: "   " })));
    await refused("empty", file(db, report({ details: "" })));
    await refused("over 2000 with whitespace", file(db, report({ details: `x${" ".repeat(2000)}` })));
    await refused("not a string", file(db, report({ details: 5 })));
  });

  test("a report is filed open, at the server time, with only its fields", async () => {
    const db = verified(BOB);
    await refused("a client time", file(db, report({ createdAt: new Date() })));
    await refused("already closed", file(db, report({ status: "CLOSED" })));
    await refused("an extra field", file(db, report({ severity: "high" })));
    const { status, ...withoutStatus } = report();
    await refused("no status", file(db, withoutStatus));
    const { reason, ...withoutReason } = report();
    await refused("no reason", file(db, withoutReason));
  });

  test("a report can name a conversation between the two users", async () => {
    await seedConversation();
    await assertSucceeds(file(verified(BOB), report({ conversationId: CONVERSATION_ID })));
    await assertSucceeds(
      file(verified(ALICE), report({ reporterUid: ALICE, reportedUid: BOB, conversationId: CONVERSATION_ID })),
    );
  });

  test("a report cannot name a conversation the two users aren't both in", async () => {
    await seedConversation();
    await seedUser(EVE, "eve");
    await refused(
      "the reporter isn't in it",
      file(verified(EVE), report({ reporterUid: EVE, conversationId: CONVERSATION_ID })),
    );
    await refused(
      "the reported user isn't in it",
      file(verified(BOB), report({ reportedUid: EVE, conversationId: CONVERSATION_ID })),
    );
    await refused("a missing conversation", file(verified(BOB), report({ conversationId: "l9_x" })));
  });

  test("a report can name a listing of the reported user, and only theirs", async () => {
    await seed("listings/l1", itemListing());
    await seed("listings/bobs", itemListing({ ownerUid: BOB }));
    await assertSucceeds(file(verified(BOB), report({ listingId: "l1" })));
    await refused("someone else's listing", file(verified(EVE), report({ reporterUid: EVE, reportedUid: BOB, listingId: "l1" })));
    await refused("the reporter's own listing", file(verified(BOB), report({ listingId: "bobs" })));
    await refused("a missing listing", file(verified(BOB), report({ listingId: "l9" })));
  });

  test("a report names at most one place", async () => {
    await seedConversation();
    await refused(
      "a conversation and a listing",
      file(verified(BOB), report({ conversationId: CONVERSATION_ID, listingId: "l1" })),
    );
  });

  test("no client can read, change or delete a report, its reporter included", async () => {
    await seed("reports/r1", { ...report(), createdAt: new Date(0) });
    for (const uid of [BOB, ALICE, EVE]) {
      const db = verified(uid);
      await assertFails(getDoc(doc(db, "reports/r1")));
      await assertFails(getDocs(collection(db, "reports")));
      await assertFails(updateDoc(doc(db, "reports/r1"), { status: "CLOSED" }));
      await assertFails(deleteDoc(doc(db, "reports/r1")));
    }
  });
});
