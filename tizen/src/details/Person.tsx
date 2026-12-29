// Someone from the cast: photo, life and best-known titles (Android's PersonModal.kt).
import { useEffect, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { getPersonDetails } from "@/lib/tmdb";
import { useKidsFilter } from "@/lib/useKids";
import type { MediaItem, PersonCredit, PersonDetails } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import { Img, sized, Spinner, useAccent, useT } from "~/ui/kit";
import { Strip } from "~/ui/Strip";

/** "1970-07-30" → "30 Jul 1970", in English like Android. */
function birthday(date: string): string {
  const [year, month, day] = date.split("-").map(Number);
  return year && month && day ? `${day} ${"Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ")[month - 1]} ${year}` : date;
}

export function Person({ person, onClose, onOpen }: { person: PersonCredit; onClose: () => void; onOpen: (item: MediaItem) => void }) {
  const t = useT();
  const accent = useAccent();
  const language = useLanguage();
  const { filter: allowed } = useKidsFilter();
  const [found, setFound] = useState<PersonDetails | null | undefined>();
  const [at, setAt] = useState(0);
  useEffect(() => { let active = true; void getPersonDetails(person.id, language).then((value) => { if (active) setFound(value); }); return () => { active = false; }; }, [person.id, language]);
  const known = allowed(found?.knownFor ?? []);
  return <Overlay onClose={onClose} className="person" onKey={(press) => {
    if (press.key === "left") { setAt((index) => Math.max(0, index - 1)); return true; }
    if (press.key === "right") { setAt((index) => Math.min(known.length - 1, index + 1)); return true; }
    if (press.key === "ok") { if (known[at]) onOpen(known[at]); return true; }
    return press.key === "up" || press.key === "down";
  }}>
    <F className="sentinel" auto />
    {found === undefined ? <div className="person-wait"><Spinner ring size={64} /></div> : found && <>
      <div className="person-side">
        <div className="person-photo"><Img src={sized(found.profilePath || person.image, 320, "profile")} fallback={<em>{found.name[0] ?? "?"}</em>} /></div>
        <h2>{found.name}</h2>
        {found.birthday && <p>{birthday(found.birthday)}</p>}
        {found.placeOfBirth && <small>{found.placeOfBirth}</small>}
      </div>
      <div className="person-main">
        {found.biography && <><h3>{t("Biography")}</h3><p>{found.biography}</p></>}
        {known.length > 0 && <><h3 className="is-known">{t("Known For")}</h3>
          <Strip count={known.length} at={at} width={440} gap={32} height={330} view={1160} free>
            {(index) => <div className={`known ${index === at ? "is-on" : ""}`} style={{ ["--ring" as string]: accent }}>
              <div><Img src={sized(known[index].backdrop || known[index].image, 440, "backdrop")} className="cover" /><span><b>{known[index].title}</b><small>{known[index].year}<i />{t(known[index].mediaType === "tv" ? "TV Series" : "Movie")}</small></span></div>
              {known[index].subtitle?.startsWith("as ") && <p>{t("as %1$s", known[index].subtitle!.slice(3))}</p>}
            </div>}
          </Strip></>}
      </div>
    </>}
  </Overlay>;
}
