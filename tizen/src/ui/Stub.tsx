// Holds the place of a page that is still being built.
import { F } from "./focus";
export const Stub = ({ name, hidden = false }: { name: string; hidden?: boolean }) => <div className="page" style={hidden ? { visibility: "hidden" } : undefined}><F className="stub" auto={!hidden}><h1>{name}</h1></F></div>;
