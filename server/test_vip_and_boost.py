import hashlib
import hmac
import json
from unittest.mock import Mock

import pytest
from google.auth.credentials import AnonymousCredentials
from google.cloud import firestore
from google.cloud.firestore_v1.async_document import AsyncDocumentReference
from google.cloud.firestore_v1.async_transaction import AsyncTransaction

from kuotex_channel_boost import recalculate_channel_level
from kuotex_vip_bot import PaymentVerificationError, process_vip_payment_webhook


@pytest.fixture
def local_firestore(monkeypatch):
    db = firestore.AsyncClient(project="kuotex-test", credentials=AnonymousCredentials())
    transaction = Mock(spec=AsyncTransaction)
    monkeypatch.setattr(db, "transaction", Mock(return_value=transaction))
    monkeypatch.setattr(firestore, "async_transactional", lambda callback: callback)
    return db, transaction


@pytest.mark.asyncio
async def test_vip_webhook_needs_configured_secret(monkeypatch, local_firestore):
    db, transaction = local_firestore
    monkeypatch.delenv("KUOTEX_VIP_WEBHOOK_SECRET", raising=False)
    with pytest.raises(PaymentVerificationError) as error:
        await process_vip_payment_webhook(db, b"{}", "")
    assert error.value.code == 503
    transaction.set.assert_not_called()
    transaction.update.assert_not_called()


@pytest.mark.asyncio
async def test_payment_preserves_lifetime_vip_and_enqueues_event(monkeypatch, local_firestore):
    db, transaction = local_firestore
    secret = "offline-test-webhook-secret"
    monkeypatch.setenv("KUOTEX_VIP_WEBHOOK_SECRET", secret)

    async def get_document(ref: AsyncDocumentReference, **kwargs):
        assert kwargs["transaction"] is transaction
        user = {"vip_status": True, "vip_expiration": 0, "available_boost_votes": 2}
        return Mock(exists=ref.path == "users/user-1", to_dict=Mock(return_value=user))

    monkeypatch.setattr(AsyncDocumentReference, "get", get_document)
    payload = json.dumps({"payment_id": "pay-1", "user_id": "user-1", "amount": 300, "currency": "XTR"}).encode()
    signature = hmac.new(secret.encode(), payload, hashlib.sha256).hexdigest()
    result = await process_vip_payment_webhook(db, payload, signature)

    assert result["data"]["vip_expiration"] == 0
    assert result["data"]["available_boost_votes"] == 6
    event_id = result["mtproto_event"]["event_id"]
    document_paths = {call.args[0].path for call in transaction.set.call_args_list}
    assert document_paths == {
        f"ledger_transactions/{result['tx_id']}",
        "idempotency_keys/pay-1",
        f"users/user-1/mtproto_events/{event_id}",
        f"chats/direct_user-1/messages/{event_id}",
    }


@pytest.mark.asyncio
async def test_channel_recalculation_uses_transaction(monkeypatch, local_firestore):
    db, transaction = local_firestore

    async def get_document(ref: AsyncDocumentReference, **kwargs):
        assert ref.path == "channels/channel-1"
        assert kwargs["transaction"] is transaction
        return Mock(exists=True, to_dict=Mock(return_value={"current_votes": 10}))

    monkeypatch.setattr(AsyncDocumentReference, "get", get_document)
    perks = await recalculate_channel_level(db, "channel-1")

    assert perks["level"] == 2
    assert perks["next_level_required_votes"] == 20
    assert transaction.update.call_args.args[1] == perks
