from collections.abc import Iterator
from contextlib import contextmanager

from diezapp.features.google_drive.application.drive_folder_service import (
    DriveFolderError,
)
from diezapp.infrastructure.google.drive_client import (
    DriveApiError,
    create_folder,
    delete_folder,
    get_authenticated_email,
    get_folder,
    list_folders,
)


@contextmanager
def _drive_errors() -> Iterator[None]:
    """Turn Drive and network failures into the folder service's own error."""
    import httpx  # slow to load; see http_client

    try:
        yield
    except DriveApiError as error:
        raise DriveFolderError(
            error.message, error.status_code, error.reason
        ) from error
    except httpx.HTTPError as error:
        raise DriveFolderError("No se pudo conectar con Google Drive") from error


class DriveFolderClient:
    async def check_access(self, access_token: str) -> str:
        with _drive_errors():
            return await get_authenticated_email(access_token)

    async def list(self, access_token: str, parent_id: str) -> list[dict[str, str]]:
        with _drive_errors():
            return await list_folders(access_token, parent_id)

    async def get(self, access_token: str, folder_id: str) -> dict[str, str]:
        with _drive_errors():
            return await get_folder(access_token, folder_id)

    async def create(self, access_token: str, folder_name: str, parent_id: str) -> str:
        with _drive_errors():
            return await create_folder(access_token, folder_name, parent_id)

    async def delete(self, access_token: str, folder_id: str) -> None:
        with _drive_errors():
            await delete_folder(access_token, folder_id)
