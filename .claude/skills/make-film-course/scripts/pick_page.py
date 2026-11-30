# Film courses only (Movies English and courses made with .claude/skills/make-film-course). Not for the Buryat course or any other: it is kept apart on purpose.
"""pick_page.py <transcript.txt> <marks.json> <out.html> [--known selection.json]: the transcript as one page to choose from.

marks.json comes from merge.py (after the glosses step). The page is one file and works offline in any browser.
Every candidate is marked in the text; colour tells who found it: green both the reader (a model) and the ranker (a program), blue only the reader, orange only
the ranker. One click takes a candidate into consideration (a dark frame and a tick), a second click takes it back. Pointing at a candidate shows, right there,
what it means in this line, its type and rank. To add a place that is not marked, select it with the mouse and press
"Add selection". "Copy picks" puts the list (phrase, line, meaning) on the clipboard. Filters: by source, and "top N" shows only the best N candidates.
--known: the words picked for the first film are outlined with a dotted line (a check of the method, not needed for a new film).
"""
import html
import json
import re
import sys

CSS = """
body{font:17px/1.55 Georgia,serif;margin:0;background:#fbf8f1;color:#1f1d1a}
#panel{position:fixed;top:0;left:0;right:0;background:#fff;border-bottom:1px solid #e6dfd0;padding:8px 24px;font:14px system-ui,sans-serif;z-index:5;display:flex;gap:16px;align-items:center;flex-wrap:wrap}
#panel button{font:14px system-ui;padding:4px 12px;border:1px solid #c9bfac;border-radius:6px;background:#fff;cursor:pointer}
#panel .lg span{padding:1px 8px;border-radius:3px;margin-right:4px}
main{max-width:860px;margin:96px auto 60px;padding:0 24px}
p{margin:0 0 6px;display:flex;gap:12px} .n{flex:0 0 52px;text-align:right;color:#a99f8a;font:12px system-ui;padding-top:5px}
.c{cursor:pointer;border-radius:3px;padding:0 1px;position:relative}
.c:hover::after{content:attr(data-tip);position:absolute;left:0;top:100%;margin-top:3px;background:#1f1d1a;color:#fff;padding:7px 11px;border-radius:7px;font:15px/1.4 system-ui,sans-serif;font-weight:400;white-space:pre-line;width:max-content;max-width:360px;z-index:9;pointer-events:none;box-shadow:0 3px 10px #0004}
.cut:hover::after{display:none}.c.up:hover::after{top:auto;bottom:100%;margin:0 0 3px}
.c.right:hover::after{left:auto;right:0}
.s-both{background:#8fd19e}.s-reader{background:#bcd7f5}.s-ranker{background:#f7cf9c}
.hide-both .s-both,.hide-reader .s-reader,.hide-ranker .s-ranker,.cut{background:none!important;cursor:text;outline:none!important}
.pick{outline:2.5px solid #1f1d1a;font-weight:600}
.pick::before{content:"\\2713 ";font-size:.8em}
.known{box-shadow:0 2px 0 -0px #6b5fa8 inset;border-bottom:2px dotted #6b5fa8}
.mine{background:#d9c8ff;outline:2.5px solid #1f1d1a;border-radius:3px;font-weight:600;cursor:pointer}
"""

JS = """
const root=document.querySelector('main');
let picks={};try{picks=JSON.parse(localStorage.getItem('picks2')||'{}')}catch(e){}
const save=()=>{try{localStorage.setItem('picks2',JSON.stringify(picks))}catch(e){}};
const K=el=>el.dataset.line+'@'+el.dataset.pos;
function paint(){document.querySelectorAll('.c').forEach(el=>el.classList.toggle('pick',!!picks[K(el)]));
 document.getElementById('cnt').textContent='taken: '+Object.keys(picks).length}
root.addEventListener('mouseover',e=>{const el=e.target.closest('.c');if(!el)return;const r=el.getBoundingClientRect();
 el.classList.toggle('up',r.bottom>window.innerHeight-130);el.classList.toggle('right',r.left>window.innerWidth-390)});
function textNodes(c){const w=document.createTreeWalker(c,NodeFilter.SHOW_TEXT),a=[];let n;while(n=w.nextNode())a.push(n);return a}
function wrapOffsets(c,s,e,key){let pos=0;for(const n of textNodes(c)){const len=n.nodeValue.length,a=Math.max(s,pos),b=Math.min(e,pos+len);
 if(a<b){let node=n;if(a>pos)node=n.splitText(a-pos);if(b-a<node.nodeValue.length)node.splitText(b-a);
  const sp=document.createElement('span');sp.className='mine';sp.dataset.key=key;node.parentNode.insertBefore(sp,node);sp.appendChild(node)}pos+=len}}
function refreshMine(){document.querySelectorAll('.mine').forEach(m=>{const p=m.parentNode;while(m.firstChild)p.insertBefore(m.firstChild,m);p.removeChild(m)});
 document.querySelectorAll('main p').forEach(p=>p.children[1]&&p.children[1].normalize());
 Object.entries(picks).forEach(([k,v])=>{if(!v.o)return;const p=document.querySelector('main p[data-line="'+v.line+'"]');if(p)wrapOffsets(p.children[1],v.o[0],v.o[1],k)})}
root.addEventListener('click',e=>{const mine=e.target.closest('.mine');if(mine){delete picks[mine.dataset.key];save();refreshMine();paint();return}
 const el=e.target.closest('.c');if(!el||el.classList.contains('cut'))return;const k=K(el);
 if(picks[k])delete picks[k];else picks[k]={t:el.textContent,line:el.dataset.line,g:el.dataset.gloss||''};save();paint()});
document.getElementById('add').onmousedown=e=>{e.preventDefault();
 const s=window.getSelection();if(!s||s.isCollapsed)return alert('Select a word or a phrase with the mouse first.');
 const r=s.getRangeAt(0),p=r.startContainer.parentElement.closest('p'),q=r.endContainer.parentElement.closest('p');
 if(!p||p!==q||!p.children[1].contains(r.startContainer))return alert('Select inside one line of the text.');
 const pre=document.createRange();pre.selectNodeContents(p.children[1]);pre.setEnd(r.startContainer,r.startOffset);
 let a=pre.toString().length,t=r.toString(),b=a+t.length;const lead=t.length-t.trimStart().length;a+=lead;b-=t.length-t.trimEnd().length;t=t.trim();if(!t||a>=b)return;
 picks[p.dataset.line+'@own'+a+'-'+b]={t:t,line:p.dataset.line,g:'',o:[a,b]};save();s.removeAllRanges();refreshMine();paint()};
document.getElementById('copy').onclick=()=>{const rows=Object.values(picks).sort((a,b)=>a.line-b.line).map(p=>p.t+'\\t(line '+p.line+')\\t'+p.g);
 navigator.clipboard.writeText(rows.join('\\n')).then(()=>alert('Copied '+rows.length+' places'),()=>prompt('Copy this:',rows.join('\\n')))};
document.getElementById('clear').onclick=()=>{if(confirm('Take back everything?')){picks={};save();refreshMine();paint()}};
document.querySelectorAll('.fs').forEach(c=>c.onchange=()=>root.classList.toggle('hide-'+c.dataset.s,!c.checked));
document.getElementById('topn').oninput=e=>{const N=+e.target.value||1e9;document.querySelectorAll('.c[data-rank]').forEach(el=>el.classList.toggle('cut',+el.dataset.rank>N))};
refreshMine();paint();
"""


def main():
    a = sys.argv[1:]
    src, mk, dest = a[0], a[1], a[2]
    data = json.load(open(mk, encoding="utf8"))
    marks = data["marks"]
    known = set()
    if "--known" in a:
        d = json.load(open(a[a.index("--known") + 1], encoding="utf8"))["iteration_1_words"]
        stop = set("that this with from have been your their them what about something someone".split())
        for p in d["picked_by_the_user"]:
            known |= {w for f in p["teach"] for w in re.findall(r"[a-z']{4,}", f.lower())}
        known |= {w for c in d["already_in_the_course_group_1"] for w in re.findall(r"[a-z']{4,}", c["word"].lower())}
        known -= stop
    kstem = {k.rstrip("sd") for k in known}
    lines = [l.strip() for l in open(src, encoding="utf8").read().splitlines() if l.strip()]
    body, nmark = [], 0
    for n, line in enumerate(lines, 1):
        out, last = [], 0
        for m in sorted(marks.get(str(n), []), key=lambda m: (m[0], -m[1])):
            s, e = m[0], m[1]
            if s < last:
                continue
            gloss = m[7] if len(m) > 7 else ""
            who = {"both": "both found it", "reader": "the reader", "ranker": "the program only"}[m[5]]
            tip = (gloss or "no meaning: the program found it, the reader did not") + "\n#" + str(m[4]) + " · " + who + ("" if m[5] == "ranker" else " · " + str(m[6]))
            cls = "c s-" + m[5] + (" known" if any(w.rstrip("sd") in kstem for w in re.findall(r"[a-z']{4,}", m[3])) else "")
            out.append(html.escape(line[last:s]))
            out.append(f'<span class="{cls}" data-line="{n}" data-pos="{s}" data-rank="{m[4]}" data-src="{m[5]}" data-reason="{html.escape(str(m[6]))}" data-gloss="{html.escape(gloss)}" data-tip="{html.escape(tip)}">{html.escape(line[s:e])}</span>')
            nmark += 1
            last = e
        out.append(html.escape(line[last:]))
        body.append(f'<p data-line="{n}"><span class="n">{n}</span><span>{"".join(out)}</span></p>')
    legend = ('<span class="lg"><span style="background:#8fd19e">both found it</span><span style="background:#bcd7f5">reader only</span><span style="background:#f7cf9c">program only</span>'
              + ('<span style="border-bottom:2px dotted #6b5fa8">picked before</span>' if known else "") + "</span>")
    page = f"""<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Transcript to choose from</title><style>{CSS}</style>
<div id="panel"><b>Click a mark to take it, click again to take it back</b>{legend}
<label><input type="checkbox" class="fs" data-s="both" checked> both</label><label><input type="checkbox" class="fs" data-s="reader" checked> reader</label><label><input type="checkbox" class="fs" data-s="ranker" checked> program</label>
<label>top <input id="topn" type="number" min="1" placeholder="all" style="width:64px"></label>
<span id="cnt"></span><button id="add">Add selection</button><button id="copy">Copy picks</button><button id="clear">Clear</button><span>{nmark} places</span></div>
<main>{"".join(body)}</main><script>{JS}</script>"""
    open(dest, "w", encoding="utf8").write(page)
    print(f"{dest}: {len(lines)} lines, {nmark} places, {len(page) // 1024} KB")


if __name__ == "__main__":
    main()
