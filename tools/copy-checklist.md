# Copy and design checklist for the website

Used for `docs/`. Collected 2026-12-20 (LLM) from public write-ups on how AI-written copy and AI-made web design give themselves away. Single signs prove nothing; fix the vagueness behind them, not only the words. † marks items taken from a summary of a source rather than its exact text.

**Copy: words**
- "leverage," "unlock," "elevate," "robust," "seamless" carry no product detail. Do instead: use the exact verb and integration you ship.
- "delve," "tapestry," "showcasing," "fostering," "intricacies" (†). Clusters are the signal. Do instead: say the plain thing.
- "boasts" meaning "has" (†). Do instead: "has."
- "serves as" / "stands as" in place of "is" (†). Do instead: "is."
- "is a testament/reminder," "stands as a testament" (verbatim). Do instead: state the fact.
- "pivotal," "crucial," "vital," "key role," "key turning point," "indelible mark" (verbatim). Do instead: name the concrete consequence or delete.
- "evolving landscape," "in today's fast-paced landscape" openers. Do instead: delete the sentence and open on the buyer's daily bottleneck.
- "setting the stage for," "marking/shaping the," "represents a shift" (verbatim). Do instead: say what changed and for whom.
- "has shaped conversations/discussions about" (verbatim). Do instead: name the actual discussion, or drop it.
- "Empower your team to unlock productivity" / sentences opening with "Empower," "Unlock," "Transform." Do instead: open with the user's action.
- "Built for modern teams," "organizations like yours," "decision-makers." Do instead: name the role, team size, stack or stage.
- "Industry reports indicate," "Experts argue," "Studies show" with no source (†). Do instead: name the source, year and link, or cut it.
- "Trusted by leading enterprises." Do instead: a named customer with a number, or cut it until verified.
- "arguably," "potentially," "may help," "it's worth noting that" (†). Do instead: delete them and state the condition under which the claim holds.
- "While specific details are limited/scarce," "not widely documented" (†). Do instead: say what is known, or drop the section.
- "I hope this email finds you well!" / "Certainly!" / "I wanted to reach out" (†). Do instead: open with the specific trigger (page, post, download).
- "Let me know if you'd like to explore synergies" / "Feel free to reach out." Do instead: one specific yes/no ask.
- "Stop chasing volume. Start building trust. The future belongs to authentic brands." Do instead: end on a concrete action or trade-off.
- "In conclusion," "Despite these challenges, the future looks bright" (†). Do instead: cut it and close on the next step.
- Formulaic headings: "Challenges and Legacy," "Future Outlook," "Awards and recognition" (†). Do instead: name the content.
- Negative parallelism: "not just X, it's Y," "not X but Y," "Y rather than X" (†). Do instead: say what the thing does.
- Rule-of-three adjective stacks: "clarity, consistency and creativity" (†). Do instead: one concrete detail or the real list.
- Trailing "-ing" clauses: "ensuring...," "fostering...," "highlighting..." (†). Do instead: cut them, or make the fact its own sentence.
- Paragraph one restates the H2 ("When it comes to measuring ROI, there are many factors"). Do instead: answer the heading's question in sentence one.
- Significance puffery: every fact gets a "reflects broader trends" clause (†). Do instead: keep the fact, drop the moral.
- Generic praise replacing a specific fact, e.g. "a revolutionary titan of industry" for a specific invention (†). Do instead: restore the unusual, specific detail.
- Leftover placeholders: "[Your Name]," "[Insert Customer Quote]," "[X%]" (†). Do instead: fill with the real value or delete before publishing.

**Copy: structure/rhythm**
- Metronomic sentences, each 14–18 words with a mid-sentence comma. Do instead: follow any 20-word sentence with one of eight words or fewer.
- Same hook, three-item middle, staccato closer in every post. Do instead: rewrite two of three from scratch.
- Every paragraph ends on a moral summary. Do instead: end on the concrete detail.
- Hedging preamble before an importance claim ("minor subject, but it matters"). Do instead: pick one.
- Vague one-source attribution ("critics argue" citing one source). Do instead: "X says," with the name.
- Blog definitions padded before the answer. Do instead: answer first, define second.
- Merge-tag email copy that fits any account ("Companies like Acme Corp often struggle..."). Do instead: add the trigger, team size or workflow break.
- Generic feature cards: icon, bold word, one generic sentence, repeated. Do instead: give at least one feature a real number or screenshot.

**Copy: punctuation/formatting**
- Frequent em dashes (†). Do instead: commas, periods or parentheses. Weak signal alone.
- Overused bold in prose and "**Label:** text" bullet lists (†). Do instead: bold almost nothing and use plain sentences.
- Title Case section headings (†). Do instead: sentence case.
- Emoji at the start of headings or list items (†). Do instead: remove them.
- Stray Markdown in rendered copy: `**bold**`, `---` rules, `#` headings (†). Do instead: strip it before pasting into the CMS.
- Tracking parameters such as `?utm_source=chatgpt.com` in links (†). Do instead: remove them and link the source directly.
- Multiple H1s or skipped heading levels (†). Do instead: one H1, then ordered levels.
- Chat-style closers left in page text: "Would you like...?", "Let me know" (†). Do instead: delete them.

**Design: visual**
- Purple-to-blue gradient hero (e.g. `from-purple-*` to `blue-*`/`pink-*`). Do instead: one accent colour from a single seed hue.
- Default indigo buttons: `bg-indigo-600 hover:bg-indigo-700`, `indigo-500` "Get Started." Do instead: a custom accent token.
- Default Tailwind palette (slate, indigo, emerald) used throughout. Do instead: replace the `colors` key in the config rather than extending it, so default classes fail the build.
- Blurred blob or gradient background behind the hero. Do instead: a flat colour or one deliberate texture.
- `rounded-2xl shadow-lg p-6` / `rounded-xl shadow-lg` on every card. Do instead: one radius vocabulary, border or flat cards, no default drop shadow.
- Inter, Roboto, Poppins or DM Sans for everything, with `font-bold` headings. Do instead: a display face for headings with a distinct sans for body (the source example pairs Fraunces with IBM Plex Sans).
- Default line-height and letter-spacing on headings. Do instead: set them deliberately, with tighter tracking on large display type.
- Uniform padding on every section and card. Do instead: tight clusters with larger gaps between groups.

**Design: layout/interaction**
- Centered hero: headline, a subhead restating it, one centered CTA. Do instead: an asymmetric grid, e.g. `grid-template-columns: minmax(2rem, 1fr) minmax(0, 38rem) minmax(0, 1fr)`, with content in one column and the visual breaking out.
- Everything centered, full-width, stacked. Do instead: offset content, overlapping elements, and elements that break the grid.
- Three identical feature cards in a row. Do instead: vary sizes, or use a list with one worked example.
- The default section order: hero, features, social proof, pricing, FAQ, footer. Do instead: reorder, or drop sections that answer nothing.
- Middle pricing tier "slightly elevated" as the only differentiator. Do instead: name the real difference between plans.
- Stock or generic illustrated mockups in place of the product. Do instead: real product screenshots.
- Placeholder testimonials. Do instead: a named quote with role and company, or none.
- A single generic CTA ("Get Started") as the only action. Do instead: name the action and what happens next.
- Shipping the first AI output from one vague prompt. Do instead: generate three or four variations and compare them.
- Prompts like "make it modern" or "make it premium." Do instead: supply brand assets, real customer language, product screenshots and one reference you like.
- Competitor-logo test: a hero that still reads true with a competitor's logo swapped in. Do instead: rewrite it around your specific customer and workflow.
- Border radius and shadows set ad hoc per component. Do instead: components read radius and shadow from theme tokens, and a lint rule fails the build on banned default classes.