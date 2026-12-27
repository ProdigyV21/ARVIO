"use client";
// The assistant's page in Settings; the assistant itself is components/assistant.
import { AssistantPanel } from "@/components/assistant/AssistantPanel";
import { requestSettings } from "@/lib/sourceSetup";
import { useAppPick } from "@/lib/store";
import { Group, SectionHeader, SettingAnchor } from "../ui";

export function AssistantSection({ openSection }: { openSection: (id: string, settingId?: string) => void }) {
  const { openDetails } = useAppPick("openDetails");
  return (
    <>
      <SectionHeader title="Assistant" description="Ask what to watch or what's on TV, let it make catalogs, arrange Live TV or change a setting." />
      <Group>
        <SettingAnchor id="assistant">
          <AssistantPanel links={{
            openSetting: openSection,
            // The title's page takes the place of Settings; closing it comes back here.
            openTitle: (item) => { requestSettings("assistant"); void openDetails(item); }
          }} />
        </SettingAnchor>
      </Group>
    </>
  );
}
