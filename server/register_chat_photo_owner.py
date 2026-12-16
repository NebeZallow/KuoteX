"""Register a verified owner of one legacy group/channel. Dry run unless --apply."""

import argparse
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]


def register(db, chat_id: str, owner_id: str, apply: bool) -> str:
    """Only create a missing ACL. Never replace photos, owners or editors."""
    if not all(re.fullmatch(r"[A-Za-z0-9_-]{1,128}", key) for key in (chat_id, owner_id)):
        raise ValueError("Invalid ID")
    target = db.collection("chat_photos").document(chat_id)
    existing = target.get().to_dict()
    if existing is not None:
        if existing.get("ownerId") != owner_id:
            raise ValueError("Already registered to a different owner")
        return "Already registered"
    chat = db.collection("chats").document(chat_id).get().to_dict() or {}
    channel = db.collection("channels").document(chat_id).get().to_dict() or {}
    if chat.get("isDirect") or not (chat.get("isGroup") or chat.get("isChannel") or channel.get("isChannel")):
        raise ValueError("Expected an existing channel or group")
    if "participants" in chat and owner_id not in chat["participants"]:
        raise ValueError("Owner is not a participant")
    for metadata in (chat, channel):
        if metadata.get("ownerId", owner_id) != owner_id:
            raise ValueError("Conflicting ownership")
    if apply:
        target.create({"ownerId": owner_id, "editors": []})
        return "Registered"
    return "Dry run: would register"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("chat_id")
    parser.add_argument("owner_uid", help="Verified creator UID from a trusted source")
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    import firebase_admin
    from firebase_admin import auth, firestore

    project = json.loads((ROOT / "firebase-applet-config.json").read_text("utf-8"))["projectId"]
    [config] = json.loads((ROOT / "firebase.json").read_text("utf-8"))["firestore"]
    database = config["database"]
    if not project or not database or database == "(default)":
        raise ValueError("Missing named database")
    app = firebase_admin.initialize_app(options={"projectId": project})
    if auth.get_user(args.owner_uid, app=app).disabled:
        raise ValueError("Inactive owner")
    db = firestore.client(app=app, database_id=database)
    print(register(db, args.chat_id, args.owner_uid, args.apply))


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"Registration stopped ({type(error).__name__}).", file=sys.stderr)
        sys.exit(1)
