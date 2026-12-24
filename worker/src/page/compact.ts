// Keeps the inline style and script readable here and small on the wire.

/** Drops the indentation and blank lines of a style sheet or script. */
export const compact = (source: string) => source.trim().replace(/\n\s+/g, "\n");
