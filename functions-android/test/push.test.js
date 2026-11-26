const test = require("node:test");
const assert = require("node:assert/strict");

const {
  isMessageNotificationId,
  notificationPushPayload,
  UPDATES_CHANNEL_ID,
} = require("../lib/push.js");

test("chat notification ids are left to the message triggers", () => {
  assert.equal(isMessageNotificationId("chat_msg1_user1"), true);
  assert.equal(isMessageNotificationId("club_msg1_user1"), true);
  assert.equal(isMessageNotificationId("Abcdef123"), false);
});

test("a notification document becomes a deep-linking updates-channel push", () => {
  const payload = notificationPushPayload(
    "notif1",
    { type: "new_post", title: "New post", message: "$body", link: "/post/abc" },
    ["token-a", "token-a", " "],
  );

  assert.ok(payload);
  assert.deepEqual(payload.tokens, ["token-a"]);
  assert.equal(payload.notification.title, "New post");
  assert.equal(payload.notification.body, "$body");
  assert.equal(payload.data.type, "new_post");
  assert.equal(payload.data.link, "/post/abc");
  assert.equal(payload.data.notificationId, "notif1");
  assert.equal(payload.android.notification.channelId, UPDATES_CHANNEL_ID);
  assert.equal(payload.android.priority, "high");
});

test("a notification with no device token is not sent", () => {
  assert.equal(notificationPushPayload("notif2", { title: "Hi" }, []), null);
});

test("missing copy falls back to readable defaults instead of empty pushes", () => {
  const payload = notificationPushPayload("notif3", {}, ["token-b"]);
  assert.ok(payload);
  assert.equal(payload.notification.title, "NextBench");
  assert.equal(payload.notification.body, "You have a new update.");
});

test("long copy is trimmed so the notification stays readable", () => {
  const payload = notificationPushPayload(
    "notif4",
    { title: "t".repeat(400), message: "m".repeat(400) },
    ["token-c"],
  );
  assert.ok(payload.notification.title.length <= 120);
  assert.ok(payload.notification.body.length <= 240);
});
