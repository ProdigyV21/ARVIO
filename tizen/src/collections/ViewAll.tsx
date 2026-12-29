// "View all" at the end of a row on Home: the whole row as a grid (Android's CategoryViewAllScreen).
import { useAppPick } from "@/lib/store";
import { useHomeRows, type HomeRow } from "~/data/homeRows";
import { useT } from "~/ui/kit";
import { GridPage } from "./Grid";

export function ViewAll({ row, hidden, onClose }: { row: HomeRow; hidden: boolean; onClose: () => void }) {
  const t = useT();
  const { openDetails } = useAppPick("openDetails");
  const { rows, load } = useHomeRows();
  const now = rows.find((entry) => entry.id === row.id) ?? row;
  return <GridPage scope={row.id} title={t(row.title)} items={now.items} loading={now.loading} more={false} empty={t("Nothing to show here yet.")} poster={row.poster} hidden={hidden}
    onNear={(index) => load(now, index, Infinity)} onOpen={(item) => void openDetails(item)} onClose={onClose} />;
}
