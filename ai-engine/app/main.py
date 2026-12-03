"""FastAPI entry point for the LawSphere local service."""

from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.core.config import settings
from app.database.session import initialize_database
from app.api.routes.documents import router as documents_router, search_router
from app.models.ollama import get_ollama_status
from app.schemas.system import ModelList, SystemStatus
from app.vector_store.qdrant import close_vector_store


@asynccontextmanager
async def lifespan(_: FastAPI):
    initialize_database()
    try:
        yield
    finally:
        close_vector_store()


app = FastAPI(
    title="LawSphere AI Engine",
    version=settings.app_version,
    description="Local API foundation for the LawSphere legal assistant.",
    lifespan=lifespan,
)
app.include_router(documents_router)
app.include_router(search_router)


@app.get("/api/v1/system/status", response_model=SystemStatus, tags=["system"])
def get_system_status() -> SystemStatus:
    """Report API, database, and local model-runtime availability."""
    ollama = get_ollama_status()
    return SystemStatus(
        app_name=settings.app_name,
        version=settings.app_version,
        status="ok",
        offline_mode=True,
        sqlite="ready",
        ollama="available" if ollama.available else "unavailable",
        installed_model_count=len(ollama.models),
    )


@app.get("/api/v1/models", response_model=ModelList, tags=["models"])
def list_local_models() -> ModelList:
    """List models already installed in the local Ollama runtime."""
    ollama = get_ollama_status()
    installed_models = set(ollama.models)

    def is_installed(configured_name: str) -> bool:
        return (
            configured_name in installed_models
            or (":" not in configured_name and f"{configured_name}:latest" in installed_models)
        )

    return ModelList(
        ollama="available" if ollama.available else "unavailable",
        models=ollama.models,
        embedding_model=settings.embedding_model,
        chat_model=settings.chat_model,
        embedding_model_installed=ollama.available and is_installed(settings.embedding_model),
        chat_model_installed=ollama.available and is_installed(settings.chat_model),
    )
