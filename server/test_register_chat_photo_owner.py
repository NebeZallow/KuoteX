from unittest.mock import Mock

import pytest

from register_chat_photo_owner import register


def database(**docs):
    db = Mock()
    collections = {name: Mock() for name in ("chat_photos", "chats", "channels")}
    db.collection.side_effect = collections.__getitem__
    for name, collection in collections.items():
        collection.document.return_value.get.return_value.to_dict.return_value = docs.get(name)
    return db, collections["chat_photos"].document.return_value


def test_only_create_verified_missing_registration():
    db, target = database(chats={"isGroup": True, "participants": ["alice"]})
    assert register(db, "group", "alice", False).startswith("Dry run")
    target.create.assert_not_called()
    assert register(db, "group", "alice", True) == "Registered"
    target.create.assert_called_once_with({"ownerId": "alice", "editors": []})


def test_leave_existing_owner_and_photo_intact():
    db, target = database(chat_photos={"ownerId": "alice", "url": "existing", "editors": ["bob"]})
    assert register(db, "group", "alice", True) == "Already registered"
    with pytest.raises(ValueError):
        register(db, "group", "bob", True)
    target.create.assert_not_called()


@pytest.mark.parametrize("doc", [
    {}, {"isDirect": True}, {"isGroup": True, "ownerId": "bob"},
    {"isChannel": True, "participants": ["bob"]},
])
def test_refuse_missing_direct_and_conflicting_profiles(doc):
    db, target = database(chats=doc)
    with pytest.raises(ValueError):
        register(db, "group", "alice", True)
    target.create.assert_not_called()
