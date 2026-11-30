---
name: research
description: "Deep research on a question or topic with a written, sourced report: compare options, look into a product, company, place, law, health or science question, market or trend. Use when the user asks to research, investigate, compare, find out everything about, or write a report on something, or when a good answer needs several sources."
license: Apache-2.0. Written for Saturn.
---

# Research

Produce a trustworthy, sourced answer, not a quick guess. Tools: `web_search` and `web_fetch` (fast, no
browser), the `subagent` tool with the `researcher` agent for parallel work, and the in-app browser
(`browser_*`) only for pages that need JavaScript or a login.

## 1. Frame it (a few seconds, no questions unless it's truly ambiguous)
Restate the question for yourself, decide what a great answer must cover, and split it into 3–5
sub-questions that can be researched independently (for a comparison: one per option plus "how do they
differ on X"). If the user's location, budget or date matters and you don't know it, assume sensibly and say so.

## 2. Research in parallel
Use the subagent tool in parallel mode: one `researcher` per sub-question (`tasks: [{agent: "researcher",
task: "<sub-question, with any context it needs>"}, …]`). For a small question, research it yourself with
web_search + web_fetch instead.

## 3. Check and fill gaps
Read the briefs. Where they conflict, or a key claim has only one weak source, look it up yourself. Prefer
recent, primary sources; note dates.

## 4. Write the report
- Start with the answer in 2–4 sentences (what the user should know or do).
- Then the findings, organised by the user's question (headings, short paragraphs or bullets, a table for
  comparisons). Every factual claim gets a citation like [3].
- Then "What's uncertain" (conflicts, gaps, things that change fast) when it matters.
- End with numbered sources: title, site, URL.
- Short questions: answer in the chat. Long reports (more than a screen or two): also save a polished file in
  `$SATURN_ARTIFACTS` (a Markdown file, or a self-contained HTML page for something visual), tell the user
  its name, and give a short summary in the chat.

Never invent sources, quotes or numbers. If something couldn't be confirmed, say so plainly.
