"""Encrypt a consistent SQLite snapshot, or restore it to a new file."""

import argparse
from contextlib import closing
import os
from pathlib import Path
import sqlite3
from tempfile import TemporaryDirectory

from cryptography.fernet import Fernet


def verify(database):
    with closing(sqlite3.connect(database.resolve().as_uri() + "?mode=ro", uri=True)) as db:
        if db.execute("PRAGMA integrity_check").fetchall() != [("ok",)]:
            raise ValueError("SQLite integrity check failed")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["backup", "restore"])
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    key = Fernet(Path(os.environ["ACCOUNTS_BACKUP_KEY"]).read_bytes().strip())
    with TemporaryDirectory() as directory:
        snapshot = Path(directory) / "snapshot.sqlite3"
        if args.action == "backup":
            with closing(sqlite3.connect(args.source.resolve().as_uri() + "?mode=ro", uri=True)) as source:
                with closing(sqlite3.connect(snapshot)) as destination:
                    source.backup(destination)
            verify(snapshot)
            output = key.encrypt(snapshot.read_bytes())
        else:
            output = key.decrypt(args.source.read_bytes())
            snapshot.write_bytes(output)
            verify(snapshot)
        fd = os.open(args.target, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
        with os.fdopen(fd, "wb") as file:
            file.write(output)


if __name__ == "__main__":
    main()
