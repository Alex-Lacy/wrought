import sys, json
sys.argv=['x','/home/user/ref']
import bloomery_rule as R
from multiprocessing import Pool
N=6
def run(ch):
    p=[R.raw_piece('clean_hematite')]*N
    o=R.smelt(p,ch); 
    return {"c":ch/N,"fe_in_g":o["charged"].get("FE",0)*R.TH.AM["FE"]/N,"bloom_g":R.grams(o["bloom"])/N,"cast_g":R.grams(o["cast"])/N,
            "carbon_in":o["carbon_in"],"bloom_c":R.wt(o["bloom"]).get("C",0),"cast_share":o["cast_share"],"slag_g":o["slag_g"]/N,
            "solids_g":R.grams(o["solids"])/N,"visc":o["visc"] if o["visc"]<1e30 else None,"feo_pct":o["feo_pct"],"feo_bulk":o.get("feo_bulk"),"share":o["shares"][0],"failed":o["failed"]}
if __name__=="__main__":
    with Pool(4) as pl: rows=pl.map(run, range(6,28))
    json.dump(rows,open('hematite_table.json','w'),indent=1)
    for r in rows: print(f"c {r['c']:.2f} bloom {r['bloom_g']:6.2f} g cast {r['cast_g']:6.2f} Cin {r['carbon_in']:.3f} bloomC {r['bloom_c']:.3f} castshare {r['cast_share']:.3f} slag {r['slag_g']:6.2f} visc {r['visc']} feo {r['feo_pct']:.0f}/{r['feo_bulk']:.0f} share {r['share']:.2f}")
