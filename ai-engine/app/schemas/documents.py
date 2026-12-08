"""Document ingestion and listing API contracts."""

from datetime import datetime
from typing import Literal
from urllib.parse import urlparse

from pydantic import BaseModel, Field, field_validator


class TextDocumentRequest(BaseModel):
    title: str = Field(min_length=1, max_length=250)
    content: str = Field(min_length=1, max_length=2_000_000)
    source: str | None = Field(default=None, max_length=2000)
    source_url: str | None = Field(default=None, max_length=2048)

    @field_validator("title")
    @classmethod
    def title_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("title must not be blank")
        return value

    @field_validator("source_url")
    @classmethod
    def source_url_must_be_http(cls, value: str | None) -> str | None:
        if value is None:
            return None
        value = value.strip() or None
        if value is None:
            return None
        parsed = urlparse(value)
        try:
            parsed.port
        except ValueError as exception:
            raise ValueError("source_url must be a valid HTTP or HTTPS URL") from exception
        if (parsed.scheme not in {"http", "https"} or not parsed.hostname
                or any(character.isspace() for character in value)):
            raise ValueError("source_url must be an absolute HTTP or HTTPS URL")
        return value


class DocumentSummary(BaseModel):
    id: str
    title: str
    source: str | None
    source_url: str | None = None
    document_type: str
    chunk_count: int
    indexed: bool
    indexed_model: str | None
    created_at: datetime


class DocumentIngestResponse(DocumentSummary):
    status: Literal["stored"]
    content_sha256: str


class DocumentListResponse(BaseModel):
    documents: list[DocumentSummary]


class DocumentIndexResponse(BaseModel):
    document_id: str
    embedding_model: str
    indexed_chunks: int
    vector_dimensions: int
    status: Literal["indexed"]


class DocumentDeleteResponse(BaseModel):
    document_id: str
    status: Literal["deleted"]
    original_file_deleted: bool


class SemanticSearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=2000)
    limit: int = Field(default=5, ge=1, le=20)
    document_id: str | None = Field(default=None, min_length=1, max_length=36)

    @field_validator("query")
    @classmethod
    def query_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("query must not be blank")
        return value

    @field_validator("document_id")
    @classmethod
    def document_id_must_not_be_blank(cls, value: str | None) -> str | None:
        if value is not None:
            value = value.strip()
            if not value:
                raise ValueError("document_id must not be blank")
        return value


class SearchResult(BaseModel):
    document_id: str
    chunk_id: int
    chunk_index: int
    title: str
    source: str | None = None
    source_url: str | None = None
    document_type: str
    text: str
    start_offset: int
    end_offset: int
    page_number: int | None = None
    score: float


class SemanticSearchResponse(BaseModel):
    query: str
    embedding_model: str
    results: list[SearchResult]


class AskRequest(SemanticSearchRequest):
    pass


class AskResponse(BaseModel):
    query: str
    answer: str
    chat_model: str
    embedding_model: str
    sources: list[SearchResult]
    citation_warnings: list[str] = Field(default_factory=list)
