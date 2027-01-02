"""The phone remote that ARVIO serves on the home network (RemoteServer.kt in the app)."""

import json
from typing import Any

from aiohttp import ClientError, ClientSession, ClientTimeout
from yarl import URL

# The TV holds a question about its state for 20 seconds when nothing changes.
TIMEOUT = ClientTimeout(total=30, sock_connect=5)


class ArvioError(Exception):
    """ARVIO did not answer: it is closed, or the TV is off."""


class ArvioUnpaired(ArvioError):
    """The token is no longer valid."""


class ArvioRefused(ArvioError):
    """ARVIO answered, and said why it will not do this."""

    def __init__(self, reason: str) -> None:
        """Keep the reason as the TV gave it."""
        super().__init__(reason)
        self.reason = reason


class ArvioClient:
    """Talks to one TV."""

    def __init__(self, session: ClientSession, host: str, port: int, token: str = "") -> None:
        """Set the TV to talk to; without a token only pairing works."""
        self._session = session
        self._address = URL.build(scheme="http", host=host, port=port)
        self._token = token

    async def pair(self, code: str) -> dict[str, Any]:
        """Trade the code on the TV's screen for its token, id and name."""
        return await self._ask("POST", "/pair", data=code)

    async def state(self, version: str) -> dict[str, Any]:
        """Return the state as soon as it is no longer the one of this version."""
        return await self._ask("GET", "/state", params={"v": version})

    async def command(self, command: dict[str, Any]) -> None:
        """Send what RemoteCommand.kt understands."""
        await self._ask("POST", "/command", data=json.dumps(command))

    async def browse(self, what: str, **parameters: str | int) -> dict[str, Any]:
        """Read one of the lists of RemoteBrowser.kt."""
        return await self._ask("GET", f"/browse/{what}", params=parameters)

    async def _ask(self, method: str, path: str, **request: Any) -> dict[str, Any]:
        try:
            async with self._session.request(
                method,
                self._address.with_path(path),
                # The TV hangs up after 5 idle seconds, which a reused connection would notice too late.
                headers={"Authorization": f"Bearer {self._token}", "Connection": "close"},
                timeout=TIMEOUT,
                allow_redirects=False,
                **request,
            ) as response:
                status = response.status
                answer = await response.json(content_type=None)
        except (ClientError, TimeoutError, ValueError) as err:
            raise ArvioError(f"No answer from ARVIO: {err!r}") from err
        if status == 401:
            raise ArvioUnpaired("ARVIO no longer accepts this token")
        if not isinstance(answer, dict):
            raise ArvioError("This is not ARVIO")
        if status != 200:
            raise ArvioRefused(str(answer.get("error")))
        return answer
