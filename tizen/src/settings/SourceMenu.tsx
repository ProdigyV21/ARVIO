// What can be done with one TV list, server, add-on or row: a panel with words (SourceMenu.kt),
// and the question before something is removed.
import { F, Overlay } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { StateLine, Switch, type State } from "./rows";

export interface Action { icon: IconName; title: string; about?: string; value?: string; on?: boolean; opens?: boolean; danger?: boolean; off?: boolean; leaves?: boolean; run: () => void }
export function SourceMenu({ title, state, detail, groups, onClose }: { title: string; state?: State | null; detail?: string; groups: Array<Array<Action | null | undefined | false>>; onClose: () => void }) {
  const filled = groups.map((group) => group.filter(Boolean) as Action[]).filter((group) => group.length);
  return <Overlay onClose={onClose} className="panel-scrim" onKey={({ key }) => key === "left" || key === "right" || key === "okLong"}>
    <div className="panel is-menu" data-scroll="y" data-group="" data-lock="all">
      <header><h2>{title}</h2>{state && <StateLine state={state} />}{detail && <p>{detail}</p>}</header>
      {filled.map((group, at) => <div key={at} className="menu-group">{group.map((action) => <F key={action.title} className={`menu-action ${action.danger ? "is-danger" : ""} ${action.off ? "is-dim" : ""}`} off={action.off} onOk={() => { if (action.leaves) onClose(); action.run(); }}>
        <Icon name={action.icon} size={20} />
        <span className="grow"><b>{action.title}</b>{action.about && <small>{action.about}</small>}</span>
        {action.value && <em>{action.value}</em>}
        {action.on !== undefined && <Switch on={action.on} small />}
        {action.opens && <Icon name="arrowRight" size={20} />}
      </F>)}</div>)}
    </div>
  </Overlay>;
}

export function ConfirmRemove({ title, text, yes, onYes, onClose }: { title: string; text: string; yes?: string; onYes: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay onClose={onClose} className="scrim is-soft" level={13}>
    <div className="remove">
      <h2>{title}</h2><p>{text}</p>
      <div data-group=""><F className="remove-button" auto onOk={onClose}>{t("Cancel")}</F><F className="remove-button is-danger" onOk={() => { onClose(); onYes(); }}>{yes ?? t("Remove")}</F></div>
    </div>
  </Overlay>;
}
