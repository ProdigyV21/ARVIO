// Where the remote was in every list of the Music page, for a visit to another page and back.
export const places = new Map<string, number>();
/** The element that opened the page on top, which gets the focus back. */
export const opened: { from: string | null } = { from: null };
