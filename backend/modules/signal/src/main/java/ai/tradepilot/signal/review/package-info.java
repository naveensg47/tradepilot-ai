/**
 * The nightly review (ADR-0043): each morning the autopilot looks back at yesterday's calls, how
 * they ended and why reads were skipped, has the AI write a few lessons, stores them with a short
 * morning report, and shows the lessons to the AI at every read that day. It finishes the daily
 * debrief planned in ADR-0015.
 */
package ai.tradepilot.signal.review;
