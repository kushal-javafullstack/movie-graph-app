// ---------------------------------------------------------------------------
// Seed data for the Movie Collaboration Graph.
// Fictional actors, directors and films (avoids depending on any licensed
// or copyrighted filmography) arranged so the graph has real structure to
// explore: a couple of hub actors, some long collaboration chains with no
// direct link, and genre overlap without direct co-starring.
//
// Idempotent: every node uses MERGE, so running this twice does not
// duplicate data. Run it via `SEED_ON_STARTUP=true`, or paste it directly
// into the Neo4j Browser / cypher-shell connected to your CognoDB instance.
// ---------------------------------------------------------------------------

UNWIND [
  {name:'Maya Chen', bornYear:1985, country:'Singapore'},
  {name:'Daniel Okafor', bornYear:1978, country:'Nigeria'},
  {name:'Elena Petrova', bornYear:1990, country:'Russia'},
  {name:'Marcus Webb', bornYear:1972, country:'USA'},
  {name:'Sofia Reyes', bornYear:1988, country:'Mexico'},
  {name:'Liam Brennan', bornYear:1980, country:'Ireland'},
  {name:'Amara Diallo', bornYear:1993, country:'Senegal'},
  {name:'Noah Kessler', bornYear:1975, country:'Germany'},
  {name:'Priya Nair', bornYear:1991, country:'India'},
  {name:'Jonas Lindqvist', bornYear:1983, country:'Sweden'},
  {name:'Isabela Costa', bornYear:1987, country:'Brazil'},
  {name:'Ethan Cole', bornYear:1970, country:'USA'},
  {name:'Yuki Tanaka', bornYear:1995, country:'Japan'},
  {name:'Ravi Malhotra', bornYear:1982, country:'India'},
  {name:'Clara Dubois', bornYear:1979, country:'France'},
  {name:'Owen Fitzgerald', bornYear:1968, country:'UK'},
  {name:'Nadia Hassan', bornYear:1989, country:'Egypt'},
  {name:'Tomas Novak', bornYear:1984, country:'Czech Republic'},
  {name:'Grace Kim', bornYear:1992, country:'South Korea'},
  {name:'Victor Alonso', bornYear:1976, country:'Spain'},
  {name:'Fatima Al-Rashid', bornYear:1990, country:'UAE'},
  {name:'Henry Ashworth', bornYear:1965, country:'UK'},
  {name:'Mei Lin', bornYear:1986, country:'China'},
  {name:'Sam Whitfield', bornYear:1994, country:'Australia'}
] AS row
MERGE (a:Actor {name: row.name})
SET a.bornYear = row.bornYear, a.country = row.country;

UNWIND ['Drama', 'Sci-Fi', 'Comedy', 'Thriller', 'Action', 'Romance'] AS g
MERGE (:Genre {name: g});

UNWIND [
  'Ingrid Solberg', 'Carlos Mendez', 'Wei Zhang', 'Fiona Byrne', 'Adebayo Johnson',
  'Renata Alves', 'Tobias Krueger', 'Layla Amin', 'Peter Halvorsen', 'Yasmin Osei'
] AS d
MERGE (:Director {name: d});

UNWIND [
  {title:'Glass Horizon', year:2015, tagline:'Some distances are measured in years.', director:'Ingrid Solberg',
   genres:['Drama','Sci-Fi'], cast:['Maya Chen','Daniel Okafor','Elena Petrova']},
  {title:'The Long Ledger', year:2018, tagline:'Every debt comes due.', director:'Carlos Mendez',
   genres:['Thriller'], cast:['Marcus Webb','Sofia Reyes','Liam Brennan']},
  {title:'Salt and Static', year:2012, tagline:'A coastline never forgets.', director:'Wei Zhang',
   genres:['Drama'], cast:['Maya Chen','Marcus Webb','Amara Diallo']},
  {title:'Nightshade Avenue', year:2020, tagline:'The city keeps its own hours.', director:'Fiona Byrne',
   genres:['Thriller','Action'], cast:['Noah Kessler','Priya Nair','Jonas Lindqvist']},
  {title:'The Cartography of Us', year:2016, tagline:'Some maps only show what you have lost.', director:'Adebayo Johnson',
   genres:['Romance','Drama'], cast:['Isabela Costa','Ethan Cole','Yuki Tanaka']},
  {title:'Echo Chamber', year:2019, tagline:'Nothing you say here is new.', director:'Renata Alves',
   genres:['Sci-Fi','Thriller'], cast:['Daniel Okafor','Ravi Malhotra','Clara Dubois']},
  {title:'Paperweight', year:2011, tagline:'It only takes a little pressure.', director:'Tobias Krueger',
   genres:['Comedy','Drama'], cast:['Owen Fitzgerald','Nadia Hassan','Tomas Novak']},
  {title:'Blue Static Radio', year:2021, tagline:'Tune in before the signal fades.', director:'Layla Amin',
   genres:['Drama','Romance'], cast:['Grace Kim','Victor Alonso','Fatima Al-Rashid']},
  {title:'The Last Ferry', year:2009, tagline:'The last crossing is always the longest.', director:'Peter Halvorsen',
   genres:['Drama'], cast:['Henry Ashworth','Mei Lin','Sam Whitfield']},
  {title:'Comet Season', year:2022, tagline:'It only passes once in a lifetime.', director:'Yasmin Osei',
   genres:['Sci-Fi','Action'], cast:['Maya Chen','Priya Nair','Jonas Lindqvist','Amara Diallo']},
  {title:'Small Hours', year:2014, tagline:'The night has its own logic.', director:'Ingrid Solberg',
   genres:['Drama','Comedy'], cast:['Sofia Reyes','Ethan Cole','Ravi Malhotra']},
  {title:'Concrete Orchard', year:2017, tagline:'Something is always growing, even here.', director:'Carlos Mendez',
   genres:['Thriller','Drama'], cast:['Elena Petrova','Liam Brennan','Nadia Hassan']},
  {title:'The Weight of Wings', year:2023, tagline:'Flight is just falling, aimed.', director:'Wei Zhang',
   genres:['Drama','Romance'], cast:['Yuki Tanaka','Clara Dubois','Tomas Novak']},
  {title:'Static Bloom', year:2013, tagline:'Something is growing in the signal.', director:'Fiona Byrne',
   genres:['Sci-Fi'], cast:['Noah Kessler','Grace Kim','Victor Alonso']},
  {title:'Harbor Lights', year:2010, tagline:'Every harbor keeps a secret tide.', director:'Adebayo Johnson',
   genres:['Drama','Thriller'], cast:['Henry Ashworth','Fatima Al-Rashid','Mei Lin']},
  {title:'The Quiet Signal', year:2020, tagline:'Listen closely. It only says it once.', director:'Renata Alves',
   genres:['Sci-Fi','Drama'], cast:['Maya Chen','Owen Fitzgerald','Sam Whitfield']}
] AS row
MERGE (m:Movie {title: row.title})
SET m.year = row.year, m.tagline = row.tagline
WITH m, row
UNWIND row.genres AS gname
MATCH (g:Genre {name: gname})
MERGE (m)-[:IN_GENRE]->(g)
WITH DISTINCT m, row
MATCH (d:Director {name: row.director})
MERGE (d)-[:DIRECTED]->(m)
WITH DISTINCT m, row
UNWIND row.cast AS aname
MATCH (a:Actor {name: aname})
MERGE (a)-[:ACTED_IN]->(m);
