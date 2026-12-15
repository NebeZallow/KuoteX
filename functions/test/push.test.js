"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { createMessagePushHandler, sanitizePreviewText } = require("../push");

function createFakeDb({ chats = {}, userTokens = {} }) {
  const deletedRefs = [];
  return {
    deletedRefs,
    collection(name) {
      if (name === "chats") {
        return {
          doc(chatId) {
            return {
              async get() {
                const data = chats[chatId];
                return { exists: Boolean(data), data: () => data };
              }
            };
          }
        };
      }
      if (name === "users") {
        return {
          doc(uid) {
            return {
              collection(sub) {
                assert.equal(sub, "fcm_tokens");
                return {
                  where(field, op, value) {
                    assert.equal(field, "enabled");
                    assert.equal(op, "==");
                    return {
                      async get() {
                        const list = (userTokens[uid] || []).filter(item => item.enabled === value);
                        return {
                          docs: list.map(item => ({
                            id: item.id,
                            data: () => item,
                            ref: {
                              path: `users/${uid}/fcm_tokens/${item.id}`,
                              async delete() {
                                deletedRefs.push(`users/${uid}/fcm_tokens/${item.id}`);
                              }
                            }
                          }))
                        };
                      }
                    };
                  }
                };
              }
            };
          }
        };
      }
      throw new Error(`Unexpected collection: ${name}`);
    }
  };
}

test("sanitizePreviewText masks encrypted envelopes and preserves readable text", () => {
  assert.equal(sanitizePreviewText("Привет, как дела?"), "Привет, как дела?");
  assert.equal(sanitizePreviewText("E2EE:abcd1234"), "Новое сообщение");
  assert.equal(sanitizePreviewText("{\"v\":1,\"ciphertext\":\"xyz\"}"), "Новое сообщение");
  assert.equal(sanitizePreviewText("   "), "Новое сообщение");
});

test("push handler sends data-only multicast to unmuted recipient tokens and skips muted chats", async () => {
  const db = createFakeDb({
    chats: {
      direct_alice_bob: {
        participants: ["alice", "bob"],
        participantNames: { alice: "Алиса", bob: "Боб" },
        isGroup: false,
        isChannel: false
      }
    },
    userTokens: {
      alice: [{ id: "t_alice", token: "token_alice", enabled: true, mutedChatIds: [] }],
      bob: [
        { id: "t_bob_active", token: "token_bob_1", enabled: true, mutedChatIds: [] },
        { id: "t_bob_muted", token: "token_bob_2", enabled: true, mutedChatIds: ["direct_alice_bob"] },
        { id: "t_bob_disabled", token: "token_bob_3", enabled: false, mutedChatIds: [] }
      ]
    }
  });

  const sentPayloads = [];
  const messaging = {
    async sendEachForMulticast(payload) {
      sentPayloads.push(payload);
      return {
        successCount: payload.tokens.length,
        responses: payload.tokens.map(() => ({ success: true }))
      };
    }
  };

  const handler = createMessagePushHandler({ db, messaging });
  const result = await handler({
    params: { chatId: "direct_alice_bob", messageId: "msg_1" },
    data: {
      data: () => ({
        senderId: "alice",
        text: "Встретимся в 18:00",
        timestamp: 1700000000000
      })
    }
  });

  assert.deepEqual(result, { sent: 1, cleanedUp: 0 });
  assert.equal(sentPayloads.length, 1);
  assert.deepEqual(sentPayloads[0].tokens, ["token_bob_1"]);
  assert.equal(sentPayloads[0].data.chatId, "direct_alice_bob");
  assert.equal(sentPayloads[0].data.senderName, "Алиса");
  assert.equal(sentPayloads[0].data.text, "Встретимся в 18:00");
  assert.equal(sentPayloads[0].android.priority, "high");
});

test("push handler cleans up unregistered tokens from Firestore", async () => {
  const db = createFakeDb({
    chats: {
      group_1: {
        participants: ["alice", "bob"],
        participantNames: { alice: "Алиса", bob: "Боб" },
        title: "Рабочий чат",
        isGroup: true,
        isChannel: false
      }
    },
    userTokens: {
      bob: [
        { id: "stale_doc", token: "stale_token", enabled: true, mutedChatIds: [] },
        { id: "fresh_doc", token: "fresh_token", enabled: true, mutedChatIds: [] }
      ]
    }
  });

  const messaging = {
    async sendEachForMulticast(payload) {
      return {
        successCount: 1,
        responses: [
          { success: false, error: { code: "messaging/registration-token-not-registered" } },
          { success: true }
        ]
      };
    }
  };

  const handler = createMessagePushHandler({ db, messaging });
  const result = await handler({
    params: { chatId: "group_1", messageId: "msg_2" },
    data: {
      data: () => ({
        senderId: "alice",
        text: "{\"v\":1,\"ciphertext\":\"secret\"}",
        timestamp: 1700000005000
      })
    }
  });

  assert.deepEqual(result, { sent: 1, cleanedUp: 1 });
  assert.deepEqual(db.deletedRefs, ["users/bob/fcm_tokens/stale_doc"]);
});
