import type { HomeRow } from "~/data/homeRows";
import { Stub } from "~/ui/Stub";
export const ViewAll = ({ row, hidden, onClose }: { row: HomeRow; hidden: boolean; onClose: () => void }) => { void onClose; return <Stub name={row.title} hidden={hidden} />; };
