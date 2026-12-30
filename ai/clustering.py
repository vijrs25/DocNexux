"""Quality-first, constrained cosine clustering. All vectors stay local."""
import numpy as np
from collections import defaultdict

def unit(v):
    n=np.linalg.norm(v)
    return v/n if n>1e-9 else v

def cluster(faces, feedback, progress=lambda:None):
    # A cluster may have at most one automatically assigned face per photo.
    # A manually verified merge may override this (collages/reflections).
    if not faces:return []
    groups=[]; pinned={}; max_groups=len(faces)
    dim=len(faces[0]['v']); sums=np.zeros((max_groups,dim),np.float32)
    centers=np.zeros_like(sums)
    def add(g,f):
        groups[g]['faces'].append(f);groups[g]['photos'].add(f['id'])
        sums[g]+=f['v'];centers[g]=unit(sums[g])
    def new(f,tag=None,label=None):
        g=len(groups);groups.append({'faces':[],'photos':set(),'tag':tag,'label':label,'active':True})
        add(g,f);return g
    # Human-confirmed examples are immutable seeds; different labels are never auto-merged.
    pending=[]
    for f in faces:
        rule=feedback.get(f['key'])
        if rule and rule.get('tag'):
            tag=rule['tag']
            if tag not in pinned:pinned[tag]=new(f,tag,rule.get('label'))
            else:add(pinned[tag],f)
        else:pending.append(f)
    pending.sort(key=lambda f:(-f['quality'],f['key']))
    for i,f in enumerate(pending):
        n=len(groups); chosen=None
        if n:
            scores=centers[:n]@f['v']
            k=min(5,n);order=np.argpartition(scores,-k)[-k:];order=order[np.argsort(scores[order])[::-1]]
            candidates=[]
            for g in order:
                g=int(g)
                if f['id'] in groups[g]['photos']:continue
                if scores[g]<.36:continue
                refs=sorted(groups[g]['faces'],key=lambda x:-x['quality'])[:6]
                best=max(float(x['v']@f['v']) for x in refs)
                score=.7*float(scores[g])+.3*best
                candidates.append((score,g))
            candidates.sort(reverse=True)
            if candidates:
                s,g=candidates[0]; margin=s-(candidates[1][0] if len(candidates)>1 else .30)
                if s>=.48 or (s>=.415 and margin>=.075 and f['quality']>=.45):
                    if not groups[g]['tag'] or not str(groups[g]['label']).startswith('Review face'):chosen=g
        if chosen is None:new(f)
        else:add(chosen,f)
        if i%200==0:progress()
    # Re-evaluate fragmented clusters after all photos have been seen.
    # Multiple exemplars plus centroid and co-occurrence constraints prevent easy chaining.
    for _ in range(3):
        active=[i for i,g in enumerate(groups) if g['active']]
        if len(active)<2:break
        changed=False
        for pos in range(0,len(active),128):
            block=active[pos:pos+128]
            scores=centers[block]@centers[active].T
            for row,a in enumerate(block):
                ga=groups[a]
                if not ga['active']:continue
                k=min(8,len(active));top=np.argpartition(scores[row],-k)[-k:]
                for col in top[np.argsort(scores[row,top])[::-1]]:
                    b=active[int(col)];gb=groups[b];s=float(scores[row,col])
                    if a==b or not gb['active'] or s<.415:continue
                    if ga['photos']&gb['photos'] or (ga['tag'] and gb['tag']):continue
                    if str(ga['label']).startswith('Review face') or str(gb['label']).startswith('Review face'):continue
                    av=sorted(ga['faces'],key=lambda x:-x['quality'])[:5]
                    bv=sorted(gb['faces'],key=lambda x:-x['quality'])[:5]
                    sim=np.array([x['v'] for x in av])@np.array([x['v'] for x in bv]).T
                    # Require corroboration from both groups, not one accidental high match.
                    if float(sim.max())<.47 or float(np.median(np.r_[sim.max(0),sim.max(1)]))<.40:continue
                    if s<.46 and min(len(av),len(bv))==1 and float(sim.max())<.50:continue
                    if gb['tag'] or (not ga['tag'] and len(gb['faces'])>len(ga['faces'])):
                        dst,src=b,a
                    else:dst,src=a,b
                    gd,gs=groups[dst],groups[src]
                    gd['faces'].extend(gs['faces']);gd['photos'].update(gs['photos'])
                    sums[dst]+=sums[src];centers[dst]=unit(sums[dst]);gs['active']=False
                    changed=True;break
            progress()
        if not changed:break
    return sorted((g for g in groups if g['active']),key=lambda g:(-len(g['photos']),min(f['key'] for f in g['faces'])))
