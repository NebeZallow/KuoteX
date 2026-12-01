"""
KuoteX Messenger - Phase 3: Automated VIP Subscription Bot & Payment Webhook Fulfillment Engine
Handles invoice webhook processing, cryptographic payload verification, Firestore atomic fulfillment,
and real-time MTProto notification event dispatch.
"""

from __future__ import annotations

import hashlib
import hmac
import json
import os
import time
import uuid
from typing import Any

from google.cloud import firestore
from google.cloud.firestore_v1.async_document import AsyncDocumentReference
from google.cloud.firestore_v1.async_transaction import AsyncTransaction


# --- Configuration & Constants ---
WEBHOOK_SECRET_ENV = "KUOTEX_VIP_WEBHOOK_SECRET"
VIP_PRICE_STARS = 300
VIP_DURATION_DAYS = 30
VIP_DURATION_MS = VIP_DURATION_DAYS * 24 * 60 * 60 * 1000  # 30 days in milliseconds
VIP_BOOST_VOTES_GRANTED = 4
VIP_ACTIVATION_MESSAGE = "⭐️ Ваша подписка KuoteX VIP успешно активирована на 30 дней!"
VIP_LIFETIME_MESSAGE = "⭐️ Платёж принят. Ваша бессрочная подписка KuoteX VIP активна."


# --- Custom Domain Exceptions ---

class PaymentVerificationError(Exception):
    def __init__(self, message: str, code: int = 400):
        super().__init__(message)
        self.code = code
        self.message = message


class DuplicateWebhookError(PaymentVerificationError):
    def __init__(self, payment_id: str):
        super().__init__(f"Payment ID '{payment_id}' has already been processed.", code=409)


# --- Cryptographic Webhook Signature Verification ---

def verify_payment_webhook_signature(
    payload_bytes: bytes, signature_header: str, secret_key: str | None = None
) -> bool:
    """
    Verifies HMAC-SHA256 signature for incoming invoice payment webhooks.
    """
    if secret_key is None:
        secret_key = os.getenv(WEBHOOK_SECRET_ENV)
    if not secret_key or not signature_header or not signature_header.isascii():
        return False

    expected_sig = hmac.new(
        key=secret_key.encode("utf-8"),
        msg=payload_bytes,
        digestmod=hashlib.sha256
    ).hexdigest()

    return hmac.compare_digest(expected_sig, signature_header)


# --- MTProto Real-Time Event Dispatcher ---

def _vip_notification_documents(
    db: firestore.AsyncClient,
    user_id: str,
    vip_expiration: int,
    available_boost_votes: int,
    system_message: str,
) -> tuple[AsyncDocumentReference, dict[str, Any], AsyncDocumentReference, dict[str, Any]]:
    now_ms = int(time.time() * 1000)
    event_id = f"evt_mtproto_{now_ms}_{uuid.uuid4().hex[:6]}"

    # Event payload matching Kotlin's MtprotoVipUpdateNotification
    event_payload = {
        "_": "updateUserVipStatus",
        "event_id": event_id,
        "user_id": user_id,
        "vip_status": True,
        "vip_expiration": vip_expiration,
        "available_boost_votes": available_boost_votes,
        "system_message": system_message,
        "timestamp": now_ms
    }

    user_event_ref = db.collection("users").document(user_id).collection("mtproto_events").document(event_id)
    system_msg_ref = db.collection("chats").document(f"direct_{user_id}").collection("messages").document(event_id)
    system_message_payload = {
        "id": event_id,
        "chat_id": f"direct_{user_id}",
        "sender": "KuoteX VIP Bot",
        "sender_id": "kuotex_vip_bot",
        "text": system_message,
        "timestamp": now_ms,
        "is_outgoing": False,
        "is_system_verified": True
    }
    return user_event_ref, event_payload, system_msg_ref, system_message_payload


async def broadcast_mtproto_vip_update(
    db: firestore.AsyncClient,
    user_id: str,
    vip_expiration: int,
    available_boost_votes: int,
    system_message: str = VIP_ACTIVATION_MESSAGE,
) -> dict[str, Any]:
    """Publish the client event and the related chat message together."""
    event_ref, event_payload, message_ref, message = _vip_notification_documents(
        db, user_id, vip_expiration, available_boost_votes, system_message
    )
    batch = db.batch()
    batch.set(event_ref, event_payload)
    batch.set(message_ref, message)
    await batch.commit()
    return event_payload


# --- Core Automated Payment & VIP Fulfillment Logic ---

def _document_id(value: object, field: str) -> str:
    if not isinstance(value, str) or not value.strip() or "/" in value or value in {".", ".."}:
        raise PaymentVerificationError(f"Invalid or missing {field}", 400)
    try:
        encoded = value.encode("utf-8")
    except UnicodeEncodeError as exc:
        raise PaymentVerificationError(f"Invalid {field}", 400) from exc
    if len(encoded) > 1500 or (value.startswith("__") and value.endswith("__")):
        raise PaymentVerificationError(f"Invalid {field}", 400)
    return value


async def process_vip_payment_webhook(
    db: firestore.AsyncClient,
    raw_payload_bytes: bytes,
    signature_header: str,
) -> dict[str, Any]:
    """
    Intercepts and processes an invoice payment webhook:
    1. Validates cryptographic signature
    2. Enforces idempotency via payment_id
    3. Atomically sets vip_status = True, extends vip_expiration by 30 days (+duration), and adds 4 boost votes
    4. Writes an immutable financial ledger entry
    5. Dispatches an MTProto real-time event to refresh the Android client instantly
    """
    secret_key = os.getenv(WEBHOOK_SECRET_ENV)
    if not secret_key:
        raise PaymentVerificationError("VIP webhook secret is not configured", 503)
    if not verify_payment_webhook_signature(raw_payload_bytes, signature_header, secret_key):
        raise PaymentVerificationError("Invalid VIP webhook signature", 401)

    try:
        data = json.loads(raw_payload_bytes.decode("utf-8"))
    except (UnicodeDecodeError, ValueError) as exc:
        raise PaymentVerificationError("Invalid JSON payload", 400) from exc
    if not isinstance(data, dict):
        raise PaymentVerificationError("Webhook payload must be a JSON object", 400)

    payment_id = _document_id(
        data.get("payment_id") or data.get("provider_payment_charge_id"), "payment_id"
    )
    user_id = _document_id(data.get("user_id"), "user_id")
    _document_id(f"direct_{user_id}", "user_id")

    if data.get("event_type", "invoice.payment_succeeded") != "invoice.payment_succeeded":
        raise PaymentVerificationError("Unsupported VIP payment event", 400)

    amount = data.get("amount")
    if isinstance(amount, str) and amount == str(VIP_PRICE_STARS):
        amount = VIP_PRICE_STARS
    if type(amount) is not int or amount != VIP_PRICE_STARS or data.get("currency") != "XTR":
        raise PaymentVerificationError("Unexpected VIP payment amount or currency", 400)

    now_ms = int(time.time() * 1000)
    tx_id = f"tx_vip_{now_ms}_{uuid.uuid4().hex[:8]}"

    idempotency_ref = db.collection("idempotency_keys").document(payment_id)
    user_ref = db.collection("users").document(user_id)
    ledger_ref = db.collection("ledger_transactions").document(tx_id)

    @firestore.async_transactional
    async def _tx_fulfill_vip(transaction: AsyncTransaction) -> tuple[dict[str, Any], dict[str, Any]]:
        # A. Idempotency Check
        idem_snap = await idempotency_ref.get(transaction=transaction)
        if idem_snap.exists:
            raise DuplicateWebhookError(payment_id)

        # B. Retrieve User Document
        user_snap = await user_ref.get(transaction=transaction)
        user_data = user_snap.to_dict() or {}

        current_vip_exp = int(user_data.get("vip_expiration", 0))
        # Extend from current expiration if still active, otherwise from now
        is_lifetime_vip = user_data.get("vip_status") is True and current_vip_exp == 0
        new_vip_exp = 0 if is_lifetime_vip else max(current_vip_exp, now_ms) + VIP_DURATION_MS

        current_votes = int(user_data.get("available_boost_votes", 0))
        new_votes = current_votes + VIP_BOOST_VOTES_GRANTED

        # C. Update User Document in Firestore
        user_update_payload: dict[str, Any] = {
            "vip_status": True,
            "vip_expiration": new_vip_exp,
            "available_boost_votes": new_votes,
            "updated_at": now_ms
        }
        if not user_snap.exists:
            user_update_payload["user_id"] = user_id
            user_update_payload["created_at"] = now_ms
            user_update_payload["balance"] = 1000
            user_update_payload["role"] = "user"
            transaction.set(user_ref, user_update_payload)
        else:
            transaction.update(user_ref, user_update_payload)

        # D. Record Immutable Financial Ledger Transaction
        ledger_entry = {
            "tx_id": tx_id,
            "idempotency_key": payment_id,
            "type": "VIP_SUBSCRIPTION",
            "from_user_id": user_id,
            "to_user_id": "system_kuotex_vip",
            "amount": VIP_PRICE_STARS,
            "currency": "XTR",
            "status": "COMMITTED",
            "metadata": {
                "plan_id": "kuotex_vip_30d",
                "days_added": VIP_DURATION_DAYS,
                "votes_granted": VIP_BOOST_VOTES_GRANTED,
                "vip_expiration": new_vip_exp
            },
            "created_at": now_ms
        }
        transaction.set(ledger_ref, ledger_entry)

        # E. Commit Idempotency Key
        transaction.set(idempotency_ref, {
            "tx_id": tx_id,
            "user_id": user_id,
            "processed_at": now_ms
        })

        event_ref, event_payload, message_ref, message = _vip_notification_documents(
            db, user_id, new_vip_exp, new_votes,
            VIP_LIFETIME_MESSAGE if is_lifetime_vip else VIP_ACTIVATION_MESSAGE,
        )
        transaction.set(event_ref, event_payload)
        transaction.set(message_ref, message)

        return {
            "user_id": user_id,
            "vip_expiration": new_vip_exp,
            "available_boost_votes": new_votes
        }, event_payload

    # Execute atomic Firestore transaction
    tx = db.transaction()
    fulfillment_result, mtproto_event = await _tx_fulfill_vip(tx)

    return {
        "status": "success",
        "message": "VIP subscription fulfilled successfully",
        "tx_id": tx_id,
        "payment_id": payment_id,
        "data": fulfillment_result,
        "mtproto_event": mtproto_event
    }
