"use client";

import { useEffect, useId, useRef, useState } from "react";

export type FieldHintTone = "info" | "warning" | "danger";
export type FieldHintAlign = "start" | "center" | "end";

export function FieldHint({
  text,
  example,
  badge,
  tone = "info",
  align = "start",
  label = "Xem giải thích trường này",
}: {
  text: string;
  example?: string;
  badge?: string;
  tone?: FieldHintTone;
  align?: FieldHintAlign;
  label?: string;
}) {
  const tooltipId = useId();
  const rootRef = useRef<HTMLSpanElement>(null);
  const [pinned, setPinned] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const open = pinned || hovered || focused;

  useEffect(() => {
    if (!open) return;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setPinned(false);
        setHovered(false);
        setFocused(false);
      }
    }
    function onPointerDown(event: MouseEvent) {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setPinned(false);
      }
    }
    window.addEventListener("keydown", onKeyDown);
    document.addEventListener("mousedown", onPointerDown);
    return () => {
      window.removeEventListener("keydown", onKeyDown);
      document.removeEventListener("mousedown", onPointerDown);
    };
  }, [open]);

  return (
    <span
      ref={rootRef}
      className={`field-hint is-${tone} align-${align}${open ? " is-open" : ""}`}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
    >
      <button
        type="button"
        className="field-hint-trigger"
        aria-label={label}
        aria-expanded={open}
        aria-describedby={open ? tooltipId : undefined}
        onFocus={() => setFocused(true)}
        onBlur={() => setFocused(false)}
        onClick={(event) => {
          event.preventDefault();
          event.stopPropagation();
          setPinned((prev) => !prev);
        }}
      >
        <span aria-hidden="true">!</span>
      </button>
      <span id={tooltipId} role="tooltip" className="field-hint-popover" aria-hidden={!open}>
        {badge ? <span className="field-hint-badge">{badge}</span> : null}
        <span className="field-hint-text">{text}</span>
        {example ? (
          <span className="field-hint-example">
            <span className="field-hint-example-label">Ví dụ:</span>{" "}
            <code>{example}</code>
          </span>
        ) : null}
      </span>
    </span>
  );
}
