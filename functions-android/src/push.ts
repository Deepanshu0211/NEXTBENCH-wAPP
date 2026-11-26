import type { MulticastMessage } from "firebase-admin/messaging";

/**
 * Notification documents whose id starts with one of these prefixes are already pushed by the
 * chat triggers (`notifyAndroidOnNewMessage`, `notifyAndroidOnNewClubMessage`). Pushing them again
 * from the generic notification trigger would show every message twice.
 */
export const MESSAGE_NOTIFICATION_PREFIXES = ["chat_", "club_"] as const;

/** Android notification channel that hosts non-message notifications (posts, listings, account). */
export const UPDATES_CHANNEL_ID = "nextbench_updates";

/** Small icon shown in the status bar; must be a white-on-transparent drawable. */
export const PUSH_SMALL_ICON = "ic_notification";

const MAX_TITLE_LENGTH = 120;
const MAX_BODY_LENGTH = 240;

export function isMessageNotificationId(notificationId: string): boolean {
  return MESSAGE_NOTIFICATION_PREFIXES.some((prefix) => notificationId.startsWith(prefix));
}

export interface NotificationDocument {
  type?: unknown;
  title?: unknown;
  message?: unknown;
  link?: unknown;
}

function text(value: unknown, limit: number): string {
  const raw = typeof value === "string" ? value.trim() : "";
  return raw.length > limit ? `${raw.slice(0, limit - 1)}…` : raw;
}

/**
 * The FCM payload for one notification document.
 *
 * No tokens means no message: callers must not send a tokenless multicast. The `notification`
 * block is what lets Android display the notification while the app is backgrounded or killed,
 * and `data` carries the deep link so a tap opens the right screen.
 */
export function notificationPushPayload(
  notificationId: string,
  document: NotificationDocument,
  tokens: string[],
): MulticastMessage | null {
  const recipients = [...new Set(tokens.filter((token) => token.trim().length > 0))];
  if (recipients.length === 0) return null;

  const title = text(document.title, MAX_TITLE_LENGTH) || "NextBench";
  const body = text(document.message, MAX_BODY_LENGTH) || "You have a new update.";
  const type = typeof document.type === "string" ? document.type : "";
  const link = typeof document.link === "string" ? document.link : "";

  return {
    tokens: recipients,
    notification: { title, body },
    data: {
      title,
      body,
      message: body,
      type,
      link,
      notificationId,
    },
    android: {
      priority: "high",
      notification: { channelId: UPDATES_CHANNEL_ID, icon: PUSH_SMALL_ICON },
    },
  };
}
