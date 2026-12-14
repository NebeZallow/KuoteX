"""Offline tests for the one-time directory migration."""

from types import SimpleNamespace
import unittest
from unittest.mock import Mock

from backfill_user_directory import directory_entry, eligible, migrate_profile


class DirectoryMigrationTest(unittest.TestCase):
    def test_only_enabled_email_and_google_accounts(self):
        user = SimpleNamespace(uid="uid_1", disabled=False, provider_data=[])
        self.assertFalse(eligible(user))
        for provider in ("phone", "password", "google.com"):
            user.provider_data = [SimpleNamespace(provider_id=provider)]
            self.assertEqual(eligible(user), provider != "phone")
        user.disabled = True
        self.assertFalse(eligible(user))
        user.disabled = False
        user.uid = "nested/path"
        self.assertFalse(eligible(user))

    def test_public_fields_only(self):
        profile = {
            "username": "@User._+-1",
            "display_name": "Алиса Иванова",
            "role": "admin",
            "balance": 500,
            "email": "private@example.org",
        }
        self.assertEqual(directory_entry(profile), {
            "username": "@user._+-1",
            "display_name": "Алиса Иванова",
            "display_name_lower": "алиса иванова",
        })

    def test_skips_unsafe_and_incomplete_profiles(self):
        for username in [
            None, 42, "user", "@", "@a b", "@a@x.org", "@" + "a" * 64,
            "@1234567", "@+1-800-123-4567", "@1.234_567",
        ]:
            with self.subTest(username=username):
                self.assertIsNone(directory_entry({"username": username, "display_name": "Alice"}))
        for name in [None, 42, "", "\t", "a" * 101, "Alice a@b.com", "+1 (800) 123-4567", "1234"]:
            with self.subTest(name=name):
                self.assertIsNone(directory_entry({"username": "@alice", "display_name": name}))

    def test_dry_run_and_repeated_apply(self):
        db, target, source, transaction = Mock(), Mock(), Mock(), Mock()
        db.collection.side_effect = {"user_directory": target, "users": source}.__getitem__
        ref = target.document.return_value
        ref.get.return_value.exists = False
        snapshot = source.document.return_value.get.return_value
        snapshot.exists = False
        self.assertEqual(migrate_profile(transaction, db, "uid"), "missing_profile")
        snapshot.exists = True
        snapshot.to_dict.return_value = {"username": "@alice"}
        self.assertEqual(migrate_profile(transaction, db, "uid"), "unsafe_profile")
        snapshot.to_dict.return_value["display_name"] = "Alice"
        self.assertEqual(migrate_profile(None, db, "uid"), "would_create")
        transaction.create.assert_not_called()
        self.assertEqual(migrate_profile(transaction, db, "uid"), "created")
        source.document.return_value.get.assert_called_with(
            field_paths=["username", "display_name"], transaction=transaction
        )
        ref.get.return_value.exists = True
        self.assertEqual(migrate_profile(transaction, db, "uid"), "existing")
        transaction.create.assert_called_once_with(ref, {
            "username": "@alice", "display_name": "Alice", "display_name_lower": "alice",
        })


if __name__ == "__main__":
    unittest.main()
