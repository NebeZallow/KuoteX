"""Publish missing search entries from existing KuoteX profiles.

Run with Application Default Credentials and firebase-admin>=6.6.0.
The default dry run reads Firebase Auth and Firestore. Use --apply to write.
"""

import argparse
from collections import Counter
import json
from pathlib import Path
import re
import sys


ROOT = Path(__file__).resolve().parents[1]


def eligible(user):
    return (
        not user.disabled
        and re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", user.uid) is not None
        and any(p.provider_id in {"password", "google.com"} for p in user.provider_data)
    )


def directory_entry(profile):
    """Keep the same public field constraints as the Android writer and rules."""
    username = profile.get("username")
    name = profile.get("display_name")
    if not isinstance(username, str) or not isinstance(name, str):
        return None
    username = username.lower()
    if (
        not re.fullmatch(r"@[a-z0-9._+-]{1,63}", username)
        or (re.fullmatch(r"@\+?[\d._-]+", username) and sum(c.isdigit() for c in username) >= 7)
        or not name.strip()
        or len(name) > 100
        or len(name.lower()) > 200
        or re.search(r"[^\s@]+@[^\s@]+", name)
        or (re.fullmatch(r"[\d\s.()+-]+", name) and re.search(r"\d", name))
    ):
        return None
    return {"username": username, "display_name": name, "display_name_lower": name.lower()}


def migrate_profile(transaction, db, uid):
    # Recheck both documents in the write transaction in case a user signs in
    # or edits their profile while the migration is running.
    target = db.collection("user_directory").document(uid)
    if target.get(field_paths=["username"], transaction=transaction).exists:
        return "existing"
    source = db.collection("users").document(uid).get(
        field_paths=["username", "display_name"], transaction=transaction
    )
    if not source.exists:
        return "missing_profile"
    entry = directory_entry(source.to_dict())
    if entry is None:
        return "unsafe_profile"
    if transaction is None:
        return "would_create"
    transaction.create(target, entry)
    return "created"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Create missing directory entries")
    args = parser.parse_args()

    import firebase_admin
    from firebase_admin import auth, firestore
    from google.cloud.firestore import transactional

    project = json.loads((ROOT / "firebase-applet-config.json").read_text("utf-8"))["projectId"]
    config = json.loads((ROOT / "firebase.json").read_text("utf-8"))
    [database_config] = config["firestore"]
    database = database_config["database"]
    if not project or not database or database == "(default)":
        raise ValueError("Missing KuoteX project or named database")
    app = firebase_admin.initialize_app(options={"projectId": project})
    db = firestore.client(app=app, database_id=database)
    migrate = transactional(migrate_profile) if args.apply else None
    counts = Counter()
    for user in auth.list_users(app=app).iterate_all():
        if not eligible(user):
            counts["ineligible"] += 1
            continue
        if migrate is not None:
            outcome = migrate(db.transaction(), db, user.uid)
        else:
            outcome = migrate_profile(None, db, user.uid)
        counts[outcome] += 1
    print("Applied" if args.apply else "Dry run", dict(counts))


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Firebase exceptions may contain a private path or auth identifier.
        print(f"Migration stopped ({type(error).__name__}).", file=sys.stderr)
        sys.exit(1)
