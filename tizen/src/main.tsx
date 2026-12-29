import "./platform/polyfills";
import "./platform/net";
import "./styles/index.css";
import { createRoot } from "react-dom/client";
import { AppProvider } from "@/lib/store";
import { registerKeys } from "./platform/tv";
import { installKeys } from "./ui/focus";
import { App } from "./App";

registerKeys();
installKeys();
createRoot(document.getElementById("app")!).render(<AppProvider><App /></AppProvider>);
