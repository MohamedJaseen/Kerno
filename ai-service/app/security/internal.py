import hmac

from fastapi import Header, HTTPException


def internal_authentication(token: str):
    if len(token) < 32 or not token.isascii() or not token.isprintable() or any(c.isspace() for c in token):
        raise ValueError("Invalid internal credential")
    expected = f"Bearer {token}".encode()

    async def authenticate(authorization: str = Header(default="")):
        if not hmac.compare_digest(authorization.encode(), expected):
            raise HTTPException(401)

    return authenticate
