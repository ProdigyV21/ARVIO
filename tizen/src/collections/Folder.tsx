import type { CatalogConfig } from "@/lib/types";
import { Stub } from "~/ui/Stub";
export const Folder = ({ folder, hidden, onClose }: { folder: CatalogConfig; hidden: boolean; onClose: () => void }) => { void onClose; return <Stub name={folder.title ?? ""} hidden={hidden} />; };
