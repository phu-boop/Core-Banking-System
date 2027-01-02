"use client";

import { createPortal } from "react-dom";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { KeyboardEvent as ReactKeyboardEvent } from "react";

type CalendarView = "days" | "months" | "years";
type DateParts = { year: number; month: number; day: number };

const WEEKDAYS = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];
const MONTHS = Array.from({ length: 12 }, (_, index) => index + 1);

function formatIsoDate({ year, month, day }: DateParts): string {
  return `${String(year).padStart(4, "0")}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

function parseIsoDate(value: string): DateParts | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return null;

  const parts = { year: Number(match[1]), month: Number(match[2]), day: Number(match[3]) };
  return formatIsoDate(parts) === value && parts.month >= 1 && parts.month <= 12 &&
    parts.day >= 1 && parts.day <= daysInMonth(parts.year, parts.month)
    ? parts
    : null;
}

function utcDate(year: number, monthIndex: number, day: number): Date {
  const date = new Date(0);
  date.setUTCFullYear(year, monthIndex, day);
  date.setUTCHours(0, 0, 0, 0);
  return date;
}

function daysInMonth(year: number, month: number): number {
  return utcDate(year, month, 0).getUTCDate();
}

function localToday(): string {
  const today = new Date();
  return formatIsoDate({
    year: today.getFullYear(),
    month: today.getMonth() + 1,
    day: today.getDate(),
  });
}

function addDays(value: string, amount: number): string {
  const parts = parseIsoDate(value);
  if (!parts) return value;
  const date = utcDate(parts.year, parts.month - 1, parts.day + amount);
  return formatIsoDate({
    year: date.getUTCFullYear(),
    month: date.getUTCMonth() + 1,
    day: date.getUTCDate(),
  });
}

function addMonths(value: string, amount: number): string {
  const parts = parseIsoDate(value);
  if (!parts) return value;
  const date = utcDate(parts.year, parts.month - 1 + amount, 1);
  const year = date.getUTCFullYear();
  const month = date.getUTCMonth() + 1;
  return formatIsoDate({ year, month, day: Math.min(parts.day, daysInMonth(year, month)) });
}

function calendarCells(year: number, month: number): (string | null)[] {
  const firstWeekday = utcDate(year, month - 1, 1).getUTCDay();
  const offset = (firstWeekday + 6) % 7;
  const count = daysInMonth(year, month);
  const cellCount = Math.ceil((offset + count) / 7) * 7;

  return Array.from({ length: cellCount }, (_, index) => {
    const day = index - offset + 1;
    return day >= 1 && day <= count ? formatIsoDate({ year, month, day }) : null;
  });
}

function displayDate(value: string): string {
  const parts = parseIsoDate(value);
  return parts
    ? `${String(parts.day).padStart(2, "0")}/${String(parts.month).padStart(2, "0")}/${parts.year}`
    : "";
}

function accessibleDate(value: string): string {
  const parts = parseIsoDate(value);
  if (!parts) return value;
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "full",
    timeZone: "UTC",
  }).format(utcDate(parts.year, parts.month - 1, parts.day));
}

function monthLabel(year: number, month: number): string {
  return new Intl.DateTimeFormat("vi-VN", {
    month: "long",
    timeZone: "UTC",
  }).format(utcDate(year, month - 1, 1));
}

function moveGridFocus(
  event: ReactKeyboardEvent<HTMLButtonElement>,
  index: number,
  count: number,
  columns: number,
  panel: HTMLDivElement | null,
) {
  const offsets: Record<string, number> = {
    ArrowLeft: -1,
    ArrowRight: 1,
    ArrowUp: -columns,
    ArrowDown: columns,
  };
  if (event.key === "Home") {
    event.preventDefault();
    const firstAvailable = Array.from(
      panel?.querySelectorAll<HTMLButtonElement>("[data-option-index]") ?? [],
    ).find((button) => !button.disabled);
    firstAvailable?.focus();
    return;
  }
  if (event.key === "End") {
    event.preventDefault();
    const options = Array.from(
      panel?.querySelectorAll<HTMLButtonElement>("[data-option-index]") ?? [],
    );
    options.reverse().find((button) => !button.disabled)?.focus();
    return;
  }

  const offset = offsets[event.key];
  if (offset === undefined) return;
  event.preventDefault();
  const next = Math.max(0, Math.min(count - 1, index + offset));
  const direction = offset < 0 ? -1 : 1;
  for (let candidate = next; candidate >= 0 && candidate < count; candidate += direction) {
    const button = panel?.querySelector<HTMLButtonElement>(
      `[data-option-index="${candidate}"]:not(:disabled)`,
    );
    if (button) {
      button.focus();
      return;
    }
  }
}

export function DateOfBirthPicker({
  id,
  value,
  onChange,
  required = true,
}: {
  id: string;
  value: string;
  onChange: (value: string) => void;
  required?: boolean;
}) {
  const calendarId = useId();
  const wrapperRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const [open, setOpen] = useState(false);
  const [view, setView] = useState<CalendarView>("days");
  const [activeDate, setActiveDate] = useState(value || localToday());
  const [yearRangeStart, setYearRangeStart] = useState(() => {
    const year = new Date().getFullYear();
    return Math.floor(year / 12) * 12;
  });

  const today = localToday();
  const todayParts = parseIsoDate(today)!;
  const activeParts = parseIsoDate(activeDate) ?? todayParts;
  const cells = calendarCells(activeParts.year, activeParts.month);
  const weeks = Array.from({ length: cells.length / 7 }, (_, week) =>
    cells.slice(week * 7, week * 7 + 7),
  );
  const focusYear = Math.min(
    Math.max(activeParts.year, yearRangeStart),
    Math.min(yearRangeStart + 11, todayParts.year),
  );
  const titleId = `${calendarId}-title`;

  function openPicker() {
    if (open) return;
    const selectedDate = parseIsoDate(value) ? value : today;
    const selectedYear = (parseIsoDate(selectedDate) ?? todayParts).year;
    setActiveDate(selectedDate);
    setYearRangeStart(Math.floor(selectedYear / 12) * 12);
    setView("days");
    setOpen(true);
  }

  function closePicker(restoreFocus = false) {
    setOpen(false);
    if (restoreFocus) inputRef.current?.focus();
  }

  function selectDate(date: string) {
    if (date > today) return;
    setActiveDate(date);
    onChange(date);
    closePicker(true);
  }

  function navigate(delta: number) {
    if (view === "days") {
      const next = addMonths(activeDate, delta);
      setActiveDate(next > today ? today : next);
    } else if (view === "months") {
      const next = addMonths(activeDate, delta * 12);
      setActiveDate(next > today ? today : next);
    } else {
      setYearRangeStart((current) => Math.max(0, current + delta * 12));
    }
  }

  function chooseYear(year: number) {
    const next = addMonths(activeDate, (year - activeParts.year) * 12);
    setActiveDate(next);
    setView("months");
  }

  function chooseMonth(month: number) {
    const next = formatIsoDate({
      year: activeParts.year,
      month,
      day: Math.min(activeParts.day, daysInMonth(activeParts.year, month)),
    });
    setActiveDate(next > today ? today : next);
    setView("days");
  }

  function handleDayKeyDown(event: ReactKeyboardEvent<HTMLButtonElement>, date: string) {
    let next: string | null = null;
    if (event.key === "ArrowLeft") next = addDays(date, -1);
    if (event.key === "ArrowRight") next = addDays(date, 1);
    if (event.key === "ArrowUp") next = addDays(date, -7);
    if (event.key === "ArrowDown") next = addDays(date, 7);
    if (event.key === "Home") {
      const dayOfWeek = utcDate(activeParts.year, activeParts.month - 1, activeParts.day).getUTCDay();
      next = addDays(date, -((dayOfWeek + 6) % 7));
    }
    if (event.key === "End") {
      const dayOfWeek = utcDate(activeParts.year, activeParts.month - 1, activeParts.day).getUTCDay();
      next = addDays(date, 6 - ((dayOfWeek + 6) % 7));
    }
    if (event.key === "PageUp") next = addMonths(date, event.shiftKey ? -12 : -1);
    if (event.key === "PageDown") next = addMonths(date, event.shiftKey ? 12 : 1);
    if (!next) return;

    event.preventDefault();
    setActiveDate(next > today ? today : next);
  }

  useEffect(() => {
    if (!open) return;
    const panel = panelRef.current;
    const selector =
      view === "days"
        ? '[data-calendar-focus="day"]'
        : view === "months"
          ? '[data-calendar-focus="month"]'
          : '[data-calendar-focus="year"]';
    const frame = window.requestAnimationFrame(() => {
      panel?.querySelector<HTMLButtonElement>(selector)?.focus({ preventScroll: true });
    });
    return () => window.cancelAnimationFrame(frame);
  }, [activeDate, open, view, yearRangeStart]);

  useEffect(() => {
    if (!open) return;
    function onPointerDown(event: PointerEvent) {
      const target = event.target;
      if (
        target instanceof Node &&
        (wrapperRef.current?.contains(target) || panelRef.current?.contains(target))
      ) {
        return;
      }
      setOpen(false);
    }
    function onFocusIn(event: FocusEvent) {
      const target = event.target;
      if (
        target instanceof Node &&
        (wrapperRef.current?.contains(target) || panelRef.current?.contains(target))
      ) {
        return;
      }
      setOpen(false);
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      event.preventDefault();
      setOpen(false);
      inputRef.current?.focus();
    }
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("focusin", onFocusIn);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("focusin", onFocusIn);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  useLayoutEffect(() => {
    if (!open) return;
    const panel = panelRef.current;
    const trigger = wrapperRef.current;
    if (!panel || !trigger) return;

    function positionPanel() {
      const panelElement = panelRef.current;
      const triggerElement = wrapperRef.current;
      if (!panelElement || !triggerElement) return;
      const triggerRect = triggerElement.getBoundingClientRect();
      const panelRect = panelElement.getBoundingClientRect();
      const gutter = 12;
      const gap = 8;
      const width = Math.min(panelRect.width, window.innerWidth - gutter * 2);
      const left = Math.max(
        gutter,
        Math.min(triggerRect.left, window.innerWidth - width - gutter),
      );
      const belowSpace = window.innerHeight - triggerRect.bottom - gutter;
      const aboveSpace = triggerRect.top - gutter;
      const placeAbove = belowSpace < panelRect.height && aboveSpace > belowSpace;
      const desiredTop = placeAbove
        ? triggerRect.top - panelRect.height - gap
        : triggerRect.bottom + gap;
      const top = Math.max(
        gutter,
        Math.min(desiredTop, window.innerHeight - panelRect.height - gutter),
      );
      panelElement.style.left = `${left}px`;
      panelElement.style.top = `${top}px`;
      panelElement.style.visibility = "visible";
    }

    positionPanel();
    window.addEventListener("resize", positionPanel);
    window.addEventListener("scroll", positionPanel, true);
    return () => {
      window.removeEventListener("resize", positionPanel);
      window.removeEventListener("scroll", positionPanel, true);
    };
  }, [activeDate, open, view, yearRangeStart]);

  const activeMonthLabel = monthLabel(activeParts.year, activeParts.month);
  const canNavigateForward =
    view === "days"
      ? activeDate.slice(0, 7) < today.slice(0, 7)
      : view === "months"
        ? activeParts.year < todayParts.year
        : yearRangeStart + 12 <= todayParts.year;

  return (
    <div className="dob-picker" ref={wrapperRef}>
      <div className="dob-picker-control">
        <svg
          aria-hidden="true"
          className="dob-picker-leading-icon"
          fill="none"
          viewBox="0 0 20 20"
        >
          <rect height="14" rx="2" stroke="currentColor" strokeWidth="1.5" width="14" x="3" y="4" />
          <path d="M6.5 2.75v3M13.5 2.75v3M3.5 8h13" stroke="currentColor" strokeLinecap="round" strokeWidth="1.5" />
        </svg>
        <input
          aria-controls={open ? calendarId : undefined}
          aria-expanded={open}
          aria-haspopup="dialog"
          aria-required="true"
          autoComplete="off"
          className="dob-picker-input"
          id={id}
          onClick={openPicker}
          onKeyDown={(event) => {
            if (event.key === "ArrowDown" || event.key === "Enter" || event.key === " ") {
              event.preventDefault();
              openPicker();
            }
          }}
          placeholder="Chọn ngày sinh"
          required={required}
          readOnly
          ref={inputRef}
          role="combobox"
          value={displayDate(value)}
        />
        <button
          aria-controls={open ? calendarId : undefined}
          aria-expanded={open}
          aria-haspopup="dialog"
          aria-label={open ? "Đóng lịch chọn ngày sinh" : "Mở lịch chọn ngày sinh"}
          className="dob-picker-trigger"
          onClick={() => (open ? closePicker(true) : openPicker())}
          type="button"
        >
          <svg aria-hidden="true" fill="none" viewBox="0 0 20 20">
            <path d="m5 7.5 5 5 5-5" stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" strokeWidth="1.7" />
          </svg>
        </button>
      </div>

      {open && typeof document !== "undefined"
        ? createPortal(
            <div
              aria-labelledby={titleId}
              className="dob-calendar"
              id={calendarId}
              ref={panelRef}
              role="dialog"
              style={{ left: 0, top: 0, visibility: "hidden" }}
            >
              <div className="dob-calendar-toolbar">
                <button
                  aria-label={
                    view === "days"
                      ? "Tháng trước"
                      : view === "months"
                        ? "Năm trước"
                        : "12 năm trước"
                  }
                  className="dob-calendar-nav"
                  onClick={() => navigate(-1)}
                  type="button"
                >
                  <svg aria-hidden="true" fill="none" viewBox="0 0 20 20">
                    <path d="m12 4-6 6 6 6" stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" strokeWidth="1.8" />
                  </svg>
                </button>
                <div className="dob-calendar-heading" id={titleId}>
                  {view === "days" ? (
                    <>
                      <button
                        aria-label={`Chọn tháng, hiện tại ${activeMonthLabel}`}
                        className="dob-calendar-heading-button"
                        onClick={() => setView("months")}
                        type="button"
                      >
                        {activeMonthLabel}
                      </button>
                      <button
                        aria-label={`Chọn năm, hiện tại ${activeParts.year}`}
                        className="dob-calendar-heading-button dob-calendar-year"
                        onClick={() => {
                          setYearRangeStart(Math.floor(activeParts.year / 12) * 12);
                          setView("years");
                        }}
                        type="button"
                      >
                        {activeParts.year}
                      </button>
                    </>
                  ) : view === "months" ? (
                    <button
                      aria-label={`Chọn năm, hiện tại ${activeParts.year}`}
                      className="dob-calendar-heading-button"
                      onClick={() => {
                        setYearRangeStart(Math.floor(activeParts.year / 12) * 12);
                        setView("years");
                      }}
                      type="button"
                    >
                      {activeParts.year}
                    </button>
                  ) : (
                    <span>
                      {yearRangeStart}–{yearRangeStart + 11}
                    </span>
                  )}
                </div>
                <button
                  aria-label={
                    view === "days"
                      ? "Tháng sau"
                      : view === "months"
                        ? "Năm sau"
                        : "12 năm sau"
                  }
                  className="dob-calendar-nav"
                  disabled={!canNavigateForward}
                  onClick={() => navigate(1)}
                  type="button"
                >
                  <svg aria-hidden="true" fill="none" viewBox="0 0 20 20">
                    <path d="m8 4 6 6-6 6" stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" strokeWidth="1.8" />
                  </svg>
                </button>
              </div>

              {view === "days" ? (
                <table
                  aria-label={`${activeMonthLabel} ${activeParts.year}`}
                  className="dob-calendar-grid"
                  role="grid"
                >
                  <thead>
                    <tr role="row">
                      {WEEKDAYS.map((weekday) => (
                        <th key={weekday} role="columnheader" scope="col">
                          {weekday}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {weeks.map((week, weekIndex) => (
                      <tr key={`week-${weekIndex}`} role="row">
                        {week.map((date, dayIndex) => {
                          if (!date) {
                            return <td aria-hidden="true" key={`empty-${weekIndex}-${dayIndex}`} />;
                          }
                          const parts = parseIsoDate(date)!;
                          const isSelected = value === date;
                          const isToday = today === date;
                          const isActive = activeDate === date;
                          const isFuture = date > today;
                          return (
                            <td aria-selected={isSelected} key={date} role="gridcell">
                              <button
                                aria-current={isToday ? "date" : undefined}
                                aria-label={accessibleDate(date)}
                                aria-pressed={isSelected}
                                className={[
                                  "dob-calendar-day",
                                  isSelected ? "is-selected" : "",
                                  isToday ? "is-today" : "",
                                ]
                                  .filter(Boolean)
                                  .join(" ")}
                                data-calendar-focus={isActive ? "day" : undefined}
                                disabled={isFuture}
                                onClick={() => selectDate(date)}
                                onKeyDown={(event) => handleDayKeyDown(event, date)}
                                type="button"
                              >
                                {parts.day}
                              </button>
                            </td>
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              ) : view === "months" ? (
                <div aria-label={`Chọn tháng năm ${activeParts.year}`} className="dob-calendar-options" role="group">
                  {MONTHS.map((month, index) => {
                    const isFuture =
                      activeParts.year > todayParts.year ||
                      (activeParts.year === todayParts.year && month > todayParts.month);
                    const isActive = activeParts.month === month;
                    return (
                      <button
                        aria-pressed={isActive}
                        className="dob-calendar-option"
                        data-calendar-focus={isActive ? "month" : undefined}
                        data-option-index={index}
                        disabled={isFuture}
                        key={month}
                        onClick={() => chooseMonth(month)}
                        onKeyDown={(event) =>
                          moveGridFocus(event, index, MONTHS.length, 3, panelRef.current)
                        }
                        type="button"
                      >
                        {monthLabel(activeParts.year, month)}
                      </button>
                    );
                  })}
                </div>
              ) : (
                <div aria-label="Chọn năm" className="dob-calendar-options" role="group">
                  {Array.from({ length: 12 }, (_, index) => yearRangeStart + index).map(
                    (year, index) => {
                      const isActive = focusYear === year;
                      return (
                        <button
                          aria-pressed={activeParts.year === year}
                          className="dob-calendar-option"
                          data-calendar-focus={isActive ? "year" : undefined}
                          data-option-index={index}
                          disabled={year > todayParts.year}
                          key={year}
                          onClick={() => chooseYear(year)}
                          onKeyDown={(event) =>
                            moveGridFocus(event, index, 12, 3, panelRef.current)
                          }
                          type="button"
                        >
                          {year}
                        </button>
                      );
                    },
                  )}
                </div>
              )}
            </div>,
            document.body,
          )
        : null}
    </div>
  );
}
