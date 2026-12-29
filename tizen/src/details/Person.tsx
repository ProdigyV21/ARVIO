// Someone from the cast: photo, life and best-known titles (Android's PersonModal.kt).
import { useEffect, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { getPersonDetails } from "@/lib/tmdb";
import { useKidsFilter } from "@/lib/useKids";
import type { MediaItem, PersonCredit, PersonDetails } from "@/lib/types";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, Img, sized, Spinner, useAccent, useDate, useT } from "~/ui/kit";
import { Strip } from "~/ui/Strip";

export function Person({ person, onClose, onOpen }: { person: PersonCredit; onClose: () => void; onOpen: (item: MediaItem) => void }) {
  const t = useT();
  const date = useDate();
  const accent = useAccent();
  const language = useLanguage();
  const { filter: allowed } = useKidsFilter();
  const [found, setFound] = useState<PersonDetails | null | undefined>();
  const [at, setAt] = useState(0);
  useEffect(() => { let active = true; void getPersonDetails(person.id, language).then((value) => { if (active) setFound(value); }); return () => { active = false; }; }, [person.id, language]);
  const known = allowed(found?.knownFor ?? []);
  void focusElement;
  return <Overlay onClose={onClose} className="person" onKey={(press) => {
    if (press.key === "left") { setAt((index) => Math.max(0, index - 1)); return true; }
    if (press.key === "right") { setAt((index) => Math.min(known.length - 1, index + 1)); return true; }
    if (press.key === "ok") { if (known[at]) onOpen(known[at]); return true; }
    return press.key === "up" || press.key === "down";
  }}>
    <F className="sentinel" auto />
    <div className="person-side">
      <div className="person-photo"><Img src={sized(found?.profilePath || person.image, 320, "profile")} fallback={<Icon name="person" size={64} />} /></div>
      <h2>{found?.name ?? person.name}</h2>
      {found?.birthday && <p>{date(found.birthday)}</p>}
      {found?.placeOfBirth && <small>{found.placeOfBirth}</small>}
    </div>
    <div className="person-main">
      {found === undefined ? <Spinner size={48} /> : <>
        {found?.biography && <><h3>{t("Biography")}</h3><p>{found.biography}</p></>}
        {known.length > 0 && <><h3>{t("Known For")}</h3>
          <Strip count={known.length} at={at} width={440} gap={32} height={330} view={1240}>
            {(index) => <div className={`known ${index === at ? "is-on" : ""}`} style={{ ["--ring" as string]: accent }}>
              <div><Img src={sized(known[index].backdrop || known[index].image, 440, "backdrop")} className="cover" /><span><b>{known[index].title}</b><small>{known[index].year}<i />{t(known[index].mediaType === "tv" ? "TV Series" : "Movie")}</small></span></div>
              {known[index].subtitle?.startsWith("as ") && <p>{t("as %1$s", known[index].subtitle!.slice(3))}</p>}
            </div>}
          </Strip></>}
      </>}
    </div>
  </Overlay>;
}
