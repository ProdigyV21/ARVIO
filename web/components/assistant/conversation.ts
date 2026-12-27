// The conversations with the assistant, one per profile. They outlive the page they are on:
// opening a title or a setting from an answer and coming back finds the answer still there.
import { useSyncExternalStore } from "react";
import type { AssistantError, AssistantProposal } from "@/lib/assistant";
import type { AppSettings } from "@/lib/types";

export interface Exchange {
  id: number;
  message: string;
  proposal?: AssistantProposal;
  error?: AssistantError;
  applied?: boolean;
  undo?: Partial<AppSettings>;
}

const NONE: Exchange[] = [];
const conversations = new Map<string, Exchange[]>();
const listeners = new Set<() => void>();
let lastId = 0;

const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };

export function useConversation(scope: string): Exchange[] {
  return useSyncExternalStore(subscribe, () => conversations.get(scope) ?? NONE, () => NONE);
}

function update(scope: string, transform: (exchanges: Exchange[]) => Exchange[]) {
  conversations.set(scope, transform(conversations.get(scope) ?? NONE));
  listeners.forEach((listener) => listener());
}

/** Adds a question that waits for its answer. One that failed makes way for it. */
export function addQuestion(scope: string, message: string): number {
  const id = ++lastId;
  update(scope, (list) => [...list.filter((exchange) => !exchange.error), { id, message }]);
  return id;
}

export function changeExchange(scope: string, id: number, patch: Partial<Exchange>) {
  update(scope, (list) => list.map((exchange) => exchange.id === id ? { ...exchange, ...patch } : exchange));
}

export const isWaiting = (exchange: Exchange) => !exchange.proposal && !exchange.error;
