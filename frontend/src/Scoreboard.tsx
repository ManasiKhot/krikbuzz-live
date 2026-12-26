import { useState } from 'react'
import { ListFilter, Radio } from 'lucide-react'
import type { Match } from './model'
import type { Connection } from './useMatch'

function Outcome({value}:{value:string}){
  const tone = value==='W' ? 'bg-rose-200 text-rose-950' :
    value==='4' || value==='6' ? 'bg-lime-300 text-emerald-950' :
    ['WD','NB'].includes(value) ? 'bg-sky-100 text-sky-950' :
    value ? 'bg-slate-100 text-emerald-950' : 'border border-dashed border-white/45'
  return <span className={'inline-grid size-7 shrink-0 place-items-center rounded-full text-xs font-extrabold sm:size-8 '+tone}
    aria-label={value==='W'?'Wicket':value==='WD'?'Wide':value==='NB'?'No-ball':value?value+' runs':'Yet to bowl'}>
    {value}
  </span>
}

export function Scoreboard({match,status}:{match:Match;status:Connection}){
  const s=match.score
  const legal=s.marks.filter(mark=>mark!=='WD' && mark!=='NB').length
  const marks=s.marks.concat(Array(6-legal).fill(''))
  const opponent=match.teams[2-s.innings]
  const target=s.result || (s.target ? 'Need '+(s.target-s.runs)+' off '+(match.oversLimit*6-s.legalBalls) : '')
  return <section aria-label="Scoreboard" className="stadium flex flex-col justify-between gap-3 rounded-3xl p-4 text-white sm:p-6">
    <div className="flex items-center justify-between gap-2 text-xs font-bold tracking-wider text-lime-200 uppercase">
      <span className="flex items-center gap-2"><Radio size={16}/> {status==='Live'?'Batting':'Saved score'} · {s.innings===1?'1st':'2nd'} innings</span>
      <span id="seq" className="rounded-full bg-black/25 px-3 py-1 text-white">#{match.seq}</span>
    </div>
    <div>
      <h2 className="text-lg font-bold tracking-tight sm:text-2xl">{s.team} <span className="mx-1 text-sm font-normal text-emerald-100">vs</span> {opponent}</h2>
      <div className="my-1 flex items-baseline gap-4" aria-live="polite" aria-atomic="true">
        <strong id="runs" className="text-[3.25rem] leading-tight font-bold tracking-tighter tabular-nums sm:text-7xl">{s.runs}/{s.wickets}</strong>
        <span className="text-lg">{s.overs} overs</span>
      </div>
      <div className="flex flex-wrap gap-x-4 text-sm"><span>Run rate <b className="ml-1">{s.runRate.toFixed(2)}</b></span>
        <b className="text-lime-200">{target}</b></div>
    </div>
    <div className="flex items-center justify-between gap-2 rounded-2xl bg-emerald-950/85 p-3">
      <div className="flex shrink-0 flex-col gap-x-2 text-xs sm:flex-row sm:text-sm">{legal===6?'Last over':'This over'}
        <b className="text-lime-200">{s.overRuns} {s.overRuns===1?'run':'runs'}</b></div>
      <div className="flex flex-wrap justify-end gap-1 sm:gap-1.5">
        {marks.map((mark,i)=><Outcome key={i} value={mark}/>)}
      </div>
    </div>
  </section>
}

export function Feed({match}:{match:Match}){
  const [highlights,setHighlights]=useState(false)
  const rows=match.recent.slice().reverse().filter(b=>!highlights || b.wicket || b.batRuns>=4).slice(0,30)
  return <section className="card">
    <div className="flex items-center justify-between gap-2">
      <h2>Ball by ball</h2>
      <button className="link flex items-center gap-1.5" aria-pressed={highlights} onClick={()=>setHighlights(!highlights)}>
        <ListFilter size={16}/> {highlights?'All balls':'Highlights only'}
      </button>
    </div>
    <ol className="mt-3 border-t border-emerald-950/10 divide-y divide-emerald-950/10">
      {rows.map(b=><li key={b.seq} className="flex items-center gap-3 py-3.5">
        <span className="w-8 shrink-0 text-sm font-semibold tabular-nums text-slate-500">{b.over-1}.{b.ball}</span>
        <Outcome value={b.outcome}/>
        <div><p className="text-sm font-semibold">{b.commentary}</p>
          <div className="mt-0.5 text-xs text-slate-600">{b.bowler} to {b.batter} · {b.score.runs}/{b.score.wickets} · #{b.seq}
            {b.source==='groq'?' · AI':''}</div></div>
      </li>)}
    </ol>
    {!rows.length && <p className="hint pt-4">{highlights?'No boundaries or wickets yet.':'Waiting for the first ball…'}</p>}
  </section>
}
