import hashlib
import hmac
import secrets
from fastapi import Depends, Header, HTTPException
from sqlalchemy.orm import Session
from .db import get_db
from .models import Device, User

def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()

def new_device_token() -> str:
    return secrets.token_urlsafe(48)

def new_account_token() -> str:
    return secrets.token_urlsafe(48)

def password_hash(password: str, salt: bytes | None = None) -> str:
    salt = salt or secrets.token_bytes(16)
    digest = hashlib.scrypt(password.encode("utf-8"), salt=salt, n=2**14, r=8, p=1)
    return "scrypt$" + salt.hex() + "$" + digest.hex()

def verify_password(password: str, encoded: str) -> bool:
    try:
        algorithm, salt_hex, digest_hex = encoded.split("$", 2)
        if algorithm != "scrypt":
            return False
        candidate = hashlib.scrypt(password.encode("utf-8"), salt=bytes.fromhex(salt_hex), n=2**14, r=8, p=1)
        return hmac.compare_digest(candidate.hex(), digest_hex)
    except (ValueError, TypeError):
        return False

def constant_time_equal(a: str, b: str) -> bool:
    return hmac.compare_digest(a, b)

def bearer_value(authorization: str | None) -> str:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Bearer token required")
    raw = authorization.removeprefix("Bearer ").strip()
    if not raw or len(raw) > 512:
        raise HTTPException(status_code=401, detail="Invalid token")
    return raw

def require_account(authorization: str | None = Header(default=None), db: Session = Depends(get_db)) -> User:
    raw = bearer_value(authorization)
    user = db.query(User).filter(User.account_token_hash == token_hash(raw)).first()
    if user is None:
        raise HTTPException(status_code=401, detail="Invalid or expired account session")
    return user

def require_device(authorization: str | None = Header(default=None), db: Session = Depends(get_db)) -> Device:
    raw = bearer_value(authorization)
    device = db.query(Device).filter(Device.token_hash == token_hash(raw), Device.revoked_at.is_(None)).first()
    if device is None:
        raise HTTPException(status_code=401, detail="Invalid or revoked device token")
    return device
