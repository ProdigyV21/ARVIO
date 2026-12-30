"use client";
import { useEffect, useLayoutEffect, useRef } from 'react';
import { useAppPick } from '@/lib/store';
import { readWebRoute, writeWebRoute, type WebRoute } from '@/lib/webNavigation';
import type { MediaItem } from '@/lib/types';
import { parsePartnerLink } from '@/lib/partnerLinks';
import { lastPageScroll, openPageAtTop, restorePageScroll, savePageScroll, trackPageScroll } from '@/lib/pageScroll';
const entryId=()=>(history.state as {page?:string}|null)?.page??'';
const newEntry=()=>({arvio:true,page:`${Date.now().toString(36)}${Math.random().toString(36).slice(2,8)}`});
export function BackHandler(){
  const app=useAppPick('view','section','query','selected','activeStream','closePlayer','setSection','setQuery','closeDetails','openDetails');const latest=useRef(app);latest.current=app;
  const initialized=useRef(false);
  const applying=useRef<WebRoute|null>(null);
  const previous=useRef('');
  const playerWasOpen=useRef(false);
  // Scroll position per history entry (lib/pageScroll): new pages open at the top, Back returns to the old place.
  const entry=useRef('');
  const shownPlace=useRef<string|null>(null);
  const leftAt=useRef(0);
  const placeChanged=useRef(false);
  useEffect(()=>trackPageScroll(),[]);
  const place=`${app.section}|${app.selected?`${app.selected.mediaType}:${app.selected.id}:${app.selected.homeServerItemId??''}`:''}`;
  useLayoutEffect(()=>{
    if(shownPlace.current===place)return;
    shownPlace.current=place;placeChanged.current=true;leftAt.current=lastPageScroll();
    if(!applying.current)openPageAtTop();
  },[place]);
  useEffect(()=>{
    if(app.view!=='app')return;
    const apply=()=>{
      // The partner handler resolves metadata after access/profile readiness.
      // Do not race it by opening an unrelated legacy title= or closing details.
      if(parsePartnerLink(location.search).status!=='none')return;
      const route=readWebRoute(new URL(location.href));
      const current=latest.current;
      // In-screen history entries (e.g. a settings section on phones) pop back to
      // the route already shown. Nothing to apply, and recording it as pending
      // would swallow the next navigation.
      const shownQuery=current.section==='search'?current.query:'';
      if(!current.selected&&!current.activeStream&&!route.title&&route.section===current.section&&route.query===shownQuery)return;
      savePageScroll(entry.current,lastPageScroll());
      applying.current=route;
      current.closePlayer();
      current.setSection(route.section);current.setQuery(route.query);
      if(!route.title){current.closeDetails();}
      else if(current.selected?.id!==route.title.id||current.selected?.mediaType!==route.title.mediaType){
        void current.openDetails({...route.title,title:'',image:'',backdrop:'',year:''} as MediaItem).catch(()=>{
          applying.current=null;current.closeDetails();
        });
      }
    };
    if(!initialized.current){initialized.current=true;apply();}
    window.addEventListener('popstate',apply);
    return()=>window.removeEventListener('popstate',apply);
  },[app.view]);
  useEffect(()=>{
    if(app.view!=='app'||!initialized.current)return;
    // Retain pending/failed title links unchanged until success or explicit cancel.
    if(parsePartnerLink(location.search).status!=='none')return;
    const title=app.selected&&!app.selected.isHomeServer&&app.selected.id>0?{id:app.selected.id,mediaType:app.selected.mediaType}:null;
    const route:WebRoute={section:app.section,query:app.section==='search'?app.query:'',title};
    const signature=JSON.stringify(route);const player=!!app.activeStream;
    if(applying.current){
      const target=applying.current;
      if(target.section!==route.section||target.query!==route.query||JSON.stringify(target.title)!==JSON.stringify(route.title))return;
      applying.current=null;previous.current=signature;playerWasOpen.current=false;
      const known=entryId();
      history.replaceState(known?history.state:newEntry(),'',writeWebRoute(new URL(location.href),route));
      entry.current=entryId();
      if(placeChanged.current&&known)restorePageScroll(known);
      placeChanged.current=false;return;
    }
    if(signature===previous.current&&player===playerWasOpen.current)return;
    const before=previous.current?JSON.parse(previous.current) as WebRoute:null;
    const queryOnly=before&&before.section===route.section&&JSON.stringify(before.title)===JSON.stringify(route.title)&&player===playerWasOpen.current;
    if(!queryOnly)savePageScroll(entry.current,placeChanged.current?leftAt.current:lastPageScroll());
    placeChanged.current=false;
    history[queryOnly?'replaceState':'pushState'](queryOnly&&entryId()?history.state:newEntry(),'',writeWebRoute(new URL(location.href),route));
    entry.current=entryId();
    previous.current=signature;playerWasOpen.current=player;
  },[app.view,app.section,app.query,app.selected,app.activeStream]);
  return null;
}
