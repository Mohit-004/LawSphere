"""Lightweight deterministic checks for generated source markers."""

import re


_SOURCE_MARKER = re.compile(r"\[S(\d+)\]", re.IGNORECASE)


def check_citation_markers(answer: str, source_count: int) -> list[str]:
    """Warn when generated citation markers are missing or out of range."""
    markers = [int(value) for value in _SOURCE_MARKER.findall(answer)]
    if not markers:
        return ["The answer contains no [S#] source markers. Review it against the returned excerpts."]

    invalid = sorted({marker for marker in markers if marker < 1 or marker > source_count})
    if invalid:
        labels = ", ".join(f"[S{marker}]" for marker in invalid)
        return [f"The answer includes source markers with no matching excerpt: {labels}."]
    return []
