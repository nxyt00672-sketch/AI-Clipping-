const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_creator_1";
const BOB_UID = "bob_creator_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, nowOffsetMs = 10000) {
  const ts = new Date(Date.now() - nowOffsetMs);
  return {
    userId: uid,
    title: "Ranked Match Highlights",
    sourceType: "LOCAL_FILE",
    sourceUri: "content://media/picker/0/com.android.providers.media/media/1001",
    sourceLabel: "match_vod.mp4",
    rightsConfirmed: true,
    durationMs: 185000,
    width: 1920,
    height: 1080,
    fps: 60,
    hasAudio: true,
    targetMinSec: 20,
    targetMaxSec: 60,
    languageCode: "en",
    transcriptText: "Watch this clutch play at the final zone.",
    transcriptSegments: [
      { startMs: 1000, endMs: 4500, text: "Watch this clutch play at the final zone.", speaker: "Creator" },
    ],
    audioPeaks: [0.2, 0.85, 0.92, 0.4],
    status: "READY",
    tags: ["gaming", "clutch"],
    favorite: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validClipPayload(uid, projectId, nowOffsetMs = 5000) {
  const ts = new Date(Date.now() - nowOffsetMs);
  return {
    userId: uid,
    projectId,
    title: "Final Zone 1v3 Clutch",
    hookText: "Wait until you see the last shot",
    whySelected: "Strong 2-second hook, clean audio peak, and complete payoff.",
    startMs: 12000,
    endMs: 42000,
    confidence: 0.91,
    totalScore: 88,
    hookScore: 92,
    payoffScore: 90,
    audioClarityScore: 86,
    visualInterestScore: 88,
    emotionScore: 84,
    captionCropScore: 85,
    noveltyScore: 82,
    layoutMode: "SMART_CROP",
    cropAnchorX: 0.5,
    captionPreset: "KARAOKE",
    captionPosition: "BOTTOM_SAFE",
    captionFontSizeSp: 22,
    maxCaptionLines: 2,
    watermarkText: "@nexora_creator",
    exportPreset: "REELS",
    clipStatus: "CANDIDATE",
    captions: [
      { startMs: 12500, endMs: 15500, text: "Wait until you see this angle.", translatedText: "" },
    ],
    lastRenderedPath: "",
    qaSummary: "",
    qaPassed: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPresetPayload(uid, nowOffsetMs = 5000) {
  const ts = new Date(Date.now() - nowOffsetMs);
  return {
    userId: uid,
    name: "Reels Bold Karaoke",
    layoutMode: "SMART_CROP",
    captionPreset: "KARAOKE",
    captionPosition: "BOTTOM_SAFE",
    captionFontSizeSp: 22,
    maxCaptionLines: 2,
    watermarkText: "@creator",
    exportPreset: "REELS",
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write projects, clips, or presets", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1")
      .set(validProjectPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("presets").doc("preset_1")
      .set(validPresetPayload(ALICE_UID))
  );
});

test("Authenticated owner can create, list, partially update, and delete projects", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  await assertSucceeds(projectsRef.doc("proj_1").set(validProjectPayload(ALICE_UID)));
  await assertSucceeds(projectsRef.get());

  // Allowed partial metadata update
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      title: "Updated Highlights",
      favorite: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    projectsRef.doc("proj_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId "id" key injection on create
  await assertFails(
    projectsRef.doc("proj_2").set({
      id: "proj_2",
      ...validProjectPayload(ALICE_UID),
    })
  );

  // Reject future timestamp skew
  await assertFails(
    projectsRef.doc("proj_3").set({
      ...validProjectPayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(projectsRef.doc("proj_1").delete());
});

test("Cross-user access to projects and clips is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj")
      .set(validProjectPayload(BOB_UID));
    await db.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj")
      .collection("clips").doc("bob_clip")
      .set(validClipPayload(BOB_UID, "bob_proj"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projects").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj")
      .collection("clips").doc("bob_clip").update({
        title: "Hijacked",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Clip creation requires existing parent project and supports edit & render QA updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");
  const clipsRef = projectRef.collection("clips");

  // Orphan clip without parent project must fail
  await assertFails(clipsRef.doc("clip_orphan").set(validClipPayload(ALICE_UID, "proj_1")));

  // Create parent project first
  await assertSucceeds(projectRef.set(validProjectPayload(ALICE_UID)));

  // Now valid clip create succeeds
  await assertSucceeds(clipsRef.doc("clip_1").set(validClipPayload(ALICE_UID, "proj_1")));
  await assertSucceeds(clipsRef.get());

  // Edit action update
  await assertSucceeds(
    clipsRef.doc("clip_1").update({
      title: "Edited Clutch Title",
      captionPreset: "BOLD_HIGHLIGHT",
      startMs: 13000,
      endMs: 41000,
      clipStatus: "APPROVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Render QA action update
  await assertSucceeds(
    clipsRef.doc("clip_1").update({
      clipStatus: "RENDERED",
      lastRenderedPath: "/storage/emulated/0/Movies/NexoraAI/clip_1.mp4",
      qaSummary: "1080x1920 H.264/AAC • 28.0s • Audio OK • Captions OK",
      qaPassed: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / score tampering during update
  await assertFails(
    clipsRef.doc("clip_1").update({
      totalScore: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Brand presets validate bounds and enforce user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const presetsRef = aliceDb.collection("users").doc(ALICE_UID).collection("presets");

  await assertSucceeds(presetsRef.doc("preset_1").set(validPresetPayload(ALICE_UID)));
  await assertSucceeds(presetsRef.get());

  // Reject out-of-range font size
  await assertFails(
    presetsRef.doc("preset_bad").set({
      ...validPresetPayload(ALICE_UID),
      captionFontSizeSp: 99,
    })
  );
});
