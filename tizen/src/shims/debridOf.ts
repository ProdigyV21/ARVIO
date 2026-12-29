import { parseDebridStream } from "@/lib/debrid";
import type { StreamSource } from "@/lib/types";
export const isDebridStream = (stream: StreamSource) => Boolean(parseDebridStream(stream.originalUrl ?? stream.url));
