import { useEffect } from "react";
import { usePrefsStore } from "@/store/prefsStore";
import { useRunsStore } from "@/store/runsStore";

export function useWorkspaceLifecycle(hasActiveRun: boolean, syncSystemTheme: () => void) {
  useEffect(() => {
    void useRunsStore.getState().loadInitial();
  }, []);

  useEffect(() => {
    const media = window.matchMedia("(prefers-color-scheme: dark)");
    media.addEventListener("change", syncSystemTheme);
    return () => media.removeEventListener("change", syncSystemTheme);
  }, [syncSystemTheme]);

  useEffect(() => {
    if (!hasActiveRun) return;
    const store = useRunsStore.getState();
    void store.pollStatus();
    const timer = window.setInterval(() => void useRunsStore.getState().pollStatus(), 4000);
    return () => window.clearInterval(timer);
  }, [hasActiveRun]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        const runs = useRunsStore.getState();
        runs.setPaletteOpen(!runs.paletteOpen);
      } else if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "b") {
        event.preventDefault();
        usePrefsStore.getState().toggleInspector();
      } else if ((event.metaKey || event.ctrlKey) && event.key === "\\") {
        event.preventDefault();
        usePrefsStore.getState().toggleLeftRail();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);
}
