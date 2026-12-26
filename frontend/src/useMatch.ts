import {useCallback, useEffect, useState} from 'react'
import {api, base, type Frame, type Leader, type Match, type Message} from './model'

export type Connection='Live'|'Connecting'|'Syncing'|'Offline'
const savedKey='krikbuzz:last-score:v2'

export function useMatch() {
  const [match,setMatch]=useState<Match>()
  const [status,setStatus]=useState<Connection>('Connecting')
  const [leaders,setLeaders]=useState<Leader[]>([])
  const [messages,setMessages]=useState<Message[]>([])
  const [chatState,setChatState]=useState('Loading messages…')
  const [boardState,setBoardState]=useState('Loading rankings…')
  const [settled,setSettled]=useState(0)
  const [recap,setRecap]=useState('')
  const [error,setError]=useState('')
  const mergeChat=useCallback((rows:Message[])=>{
    setMessages(old=>{
      const byId=new Map([...old,...rows].map(m=>[m.id,m]))
      return [...byId.values()].sort((a,b)=>a.id-b.id).slice(-50)
    })
  },[])

  useEffect(()=>{
    let stopped=false, retry=600, timer=0, hide=0, loading=false, boardVersion=0
    let socket:WebSocket|undefined, current:Match|undefined

    function render(m:Match) {
      setMatch(m)
      try { localStorage.setItem(savedKey,JSON.stringify(m)) } catch { /* Private browsing */ }
    }
    function recover(){
      if (stopped) return
      clearTimeout(timer)
      setStatus(navigator.onLine?'Connecting':'Offline')
      timer=window.setTimeout(connect,retry)
      retry=Math.min(8000,retry*2)
    }
    function refresh(){
      const version=++boardVersion
      setChatState('Loading messages…')
      setBoardState('Loading rankings…')
      api<{messages:Message[]}>(base+'chat').then(r=>{
        mergeChat(r.messages)
        setChatState('')
      }).catch(()=>setChatState('Messages unavailable. Reload to retry.'))
      api<{leaderboard:Leader[]}>(base+'leaderboard').then(r=>{
        if(version===boardVersion) {setLeaders(r.leaderboard);setBoardState('')}
      }).catch(()=>{if(version===boardVersion) setBoardState('Rankings unavailable. Reload to retry.')})
      setSettled(x=>x+1)
    }
    async function connect(){
      if(stopped || loading || (socket && socket.readyState<2)) return
      clearTimeout(timer)
      if(!current) {
        loading=true
        try {
          current=(await api<{matches:Match[]}>('/api/matches')).matches[0]
          if(stopped) return
          render(current)
        } catch {
          try { current=JSON.parse(localStorage.getItem(savedKey)||'null') || undefined } catch {}
          if(current) render(current)
          else setError('The match is unavailable. Reconnecting automatically…')
          return recover()
        } finally { loading=false }
      }
      if (!navigator.onLine) return recover()
      const scheme=location.protocol==='https:'?'wss:':'ws:'
      const ws=new WebSocket(scheme+'//'+location.host+'/ws?matchId=demo&sync=1&since='+current.seq)
      socket=ws
      let replay=true, balls=0, runs=0, wickets=0
      ws.onopen=()=>setStatus('Syncing')
      ws.onclose=()=>{ if(socket===ws) recover() }
      ws.onmessage=event=>{
        if(stopped || ws!==socket || ws.readyState!==1 || !current) return
        const f:Frame=JSON.parse(event.data)
        switch(f.type){
          case 'reset':
            current=undefined
            localStorage.removeItem(savedKey)
            return ws.close()
          case 'caught_up':
            if(f.through!==current.seq) return ws.close()
            replay=false
            retry=600
            setError('')
            render(current)
            setStatus('Live')
            refresh()
            if(balls){
              setRecap('While you were away · '+balls+' deliveries · '+runs+' runs · '+wickets+' wickets')
              clearTimeout(hide)
              hide=window.setTimeout(()=>setRecap(''),12000)
            }
            break
          case 'ball': {
            // Only a contiguous delivery can advance the cursor, including wides.
            if(f.seq<=current.seq) return
            if(f.seq!==current.seq+1) return ws.close()
            const previous=f.roundId===current.score.roundId ? current.recent : []
            current={...current,seq:f.seq,score:f.score,next:f.next,recent:[...previous,f].slice(-60)}
            if(replay){ balls++; runs+=f.runs; wickets+=Number(f.wicket) }
            else render(current)
            break
          }
          case 'commentary':
            current={...current,recent:current.recent.map(b=>b.seq===f.ballSeq
              ? {...b,commentary:f.text,source:f.source} : b)}
            render(current)
            break
          case 'chat': mergeChat([f]); break
          case 'leaderboard':
            boardVersion++
            setBoardState('')
            setLeaders(f.leaderboard)
            setSettled(x=>x+1)
            break
        }
      }
    }
    function offline(){ socket?.close(); setStatus('Offline') }
    void connect()
    window.addEventListener('online',connect)
    window.addEventListener('offline',offline)
    return ()=>{
      stopped=true
      clearTimeout(timer)
      clearTimeout(hide)
      socket?.close()
      window.removeEventListener('online',connect)
      window.removeEventListener('offline',offline)
    }
  },[mergeChat])
  return {match,status,leaders,messages,mergeChat,chatState,boardState,settled,recap,error}
}
