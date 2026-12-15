"use strict";

const INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token"
]);

function sanitizePreviewText(rawText) {
  if (typeof rawText !== "string") return "Новое сообщение";
  const trimmed = rawText.trim();
  if (!trimmed) return "Новое сообщение";
  if (
    trimmed.startsWith("E2EE:") ||
    (trimmed.startsWith("{") && (trimmed.includes("\"v\"") || trimmed.includes("\"ciphertext\"")))
  ) {
    return "Новое сообщение";
  }
  return trimmed.slice(0, 300);
}

function createMessagePushHandler({ db, messaging }) {
  return async function handleMessageCreated(event) {
    const messageSnap = event?.data;
    const messageData = typeof messageSnap?.data === "function" ? messageSnap.data() : messageSnap;
    const chatId = event?.params?.chatId || messageData?.chatId;
    const messageId = event?.params?.messageId || messageData?.id || "";

    if (!chatId || !messageData || !messageData.senderId) {
      return { sent: 0, skipped: "INVALID_EVENT" };
    }

    const senderId = String(messageData.senderId);
    const chatDoc = await db.collection("chats").doc(chatId).get();
    if (!chatDoc.exists) {
      return { sent: 0, skipped: "CHAT_NOT_FOUND" };
    }

    const chatData = chatDoc.data() || {};
    const participants = Array.isArray(chatData.participants) ? chatData.participants : [];
    const recipients = participants.filter(uid => typeof uid === "string" && uid.length > 0 && uid !== senderId);
    if (recipients.length === 0) {
      return { sent: 0, skipped: "NO_RECIPIENTS" };
    }

    const participantNames = chatData.participantNames && typeof chatData.participantNames === "object"
      ? chatData.participantNames
      : {};
    const senderName = String(
      messageData.senderDisplayName ||
      participantNames[senderId] ||
      "Пользователь"
    ).slice(0, 120);

    const isChannel = Boolean(chatData.isChannel);
    const isGroup = Boolean(chatData.isGroup);
    const isBot = senderId.toLowerCase().startsWith("bot_");
    const chatTitle = String(chatData.title || chatData.name || senderName).slice(0, 160);
    const previewText = sanitizePreviewText(messageData.text);
    const timestamp = Number(messageData.timestamp) || Date.now();

    const tokenEntries = [];
    const seenTokens = new Set();

    for (const recipientUid of recipients) {
      const tokenSnap = await db
        .collection("users")
        .doc(recipientUid)
        .collection("fcm_tokens")
        .where("enabled", "==", true)
        .get();

      for (const doc of tokenSnap.docs) {
        const tokenData = doc.data() || {};
        const token = typeof tokenData.token === "string" ? tokenData.token.trim() : "";
        const mutedChatIds = Array.isArray(tokenData.mutedChatIds) ? tokenData.mutedChatIds : [];
        if (!token || mutedChatIds.includes(chatId) || seenTokens.has(token)) {
          continue;
        }
        seenTokens.add(token);
        tokenEntries.push({ token, ref: doc.ref });
      }
    }

    if (tokenEntries.length === 0) {
      return { sent: 0, skipped: "NO_ELIGIBLE_TOKENS" };
    }

    const dataPayload = {
      chatId: String(chatId),
      messageId: String(messageId),
      senderId,
      senderName,
      chatTitle,
      text: previewText,
      isGroup: String(isGroup),
      isChannel: String(isChannel),
      isBot: String(isBot),
      timestamp: String(timestamp)
    };

    const batchSize = 500;
    let totalSent = 0;
    let cleanedUp = 0;

    for (let i = 0; i < tokenEntries.length; i += batchSize) {
      const chunk = tokenEntries.slice(i, i + batchSize);
      const response = await messaging.sendEachForMulticast({
        tokens: chunk.map(item => item.token),
        data: dataPayload,
        android: {
          priority: "high"
        }
      });

      totalSent += Number(response.successCount) || 0;
      const cleanupDeletes = [];
      if (Array.isArray(response.responses)) {
        response.responses.forEach((res, idx) => {
          const code = res?.error?.code;
          if (!res?.success && INVALID_TOKEN_CODES.has(code) && chunk[idx]?.ref?.delete) {
            cleanedUp++;
            cleanupDeletes.push(chunk[idx].ref.delete().catch(() => null));
          }
        });
      }
      if (cleanupDeletes.length > 0) {
        await Promise.all(cleanupDeletes);
      }
    }

    return { sent: totalSent, cleanedUp };
  };
}

module.exports = {
  createMessagePushHandler,
  sanitizePreviewText
};
