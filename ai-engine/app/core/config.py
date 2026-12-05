"""Environment-based settings for the local API."""

from pathlib import Path

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

_PROJECT_ROOT = Path(__file__).resolve().parents[3]


class Settings(BaseSettings):
    app_name: str = "LawSphere"
    app_version: str = "0.1.0"
    host: str = "127.0.0.1"
    port: int = 8000
    database_path: Path = _PROJECT_ROOT / "local-data" / "database" / "lawsphere.db"
    ollama_base_url: str = "http://127.0.0.1:11434"
    ollama_timeout_seconds: float = 1.5
    embedding_model: str = "embeddinggemma"
    embedding_batch_size: int = 32
    embedding_timeout_seconds: float = 120.0
    chat_model: str = "llama3.2"
    chat_timeout_seconds: float = 180.0
    ocr_enabled: bool = True
    ocr_language: str = "eng"
    ocr_dpi: int = 200
    ocr_tessdata_path: Path | None = None
    vector_store_path: Path = _PROJECT_ROOT / "local-data" / "vectors"
    vector_collection_prefix: str = "lawsphere_chunks"
    chunk_size: int = Field(default=1200, gt=0)
    chunk_overlap: int = Field(default=160, ge=0)

    @model_validator(mode="after")
    def validate_chunk_overlap(self) -> "Settings":
        if self.chunk_overlap >= self.chunk_size:
            raise ValueError("chunk_overlap must be smaller than chunk_size")
        return self

    model_config = SettingsConfigDict(
        env_prefix="LAWSPHERE_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )


settings = Settings()
