/*
 * FestMesh crowd model: shared by the simulator page (simulator/index.html) and the organiser
 * dashboard (a copy lives in app/src/main/assets/control/dashboard/, like venue.json in control/).
 * Owned by person A. Plain script, no build step: it sets window.FestCrowdModel.
 *
 * World: the cropped Nibiru 2026 map (venue.json), 722 x 465 m, x to the east, y to the south,
 * in metres from the top-left corner. Fractions below are the venue.json x / y of each place.
 *
 *  crowdPoint(rnd)          one person: 75 % gather around an attractor (weighted, Gaussian spread
 *                           per type), 25 % anywhere on the site. Returns [x, y] in metres.
 *  makeSampler(boost)       the same, with a weight multiplier per attractor, e.g. a stage x3 while a
 *                           set is on (boost(lm) gets an LM entry, returns a number >= 0).
 *  zoneOf(x, y)             the app's zone rule (Venue.zoneOf): index into PLACES of the nearest place
 *                           whose zone circle contains the point, or -1 between places.
 *  PLACES[i]                [id, x fraction, y fraction, type, name] for every venue.json landmark;
 *                           the id is the placeId used by AppState.crowd and /state.
 *  ZONE_RADIUS_M, CAPACITY  per type, copies of LandmarkType.zoneRadiusM() and Crowds.capacity().
 *  festivalDay(opts)        a whole simulated day, one /history-shaped snapshot a minute (see below).
 */
(function (g) {
  "use strict";
  const WORLD_W = 722, WORLD_H = 465;
  const CROP = { x: 1480, y: 385, w: 2360, h: 1520 };       // crop of nibiru_map.webp used by the app

  // Crowd attractors: [x fraction, y fraction, type, name, crowd weight]
  const LM = [[0.7322,0.1961,"stage","Nibiru Central Stage",6],[0.1127,0.4138,"sport","Roller rink by Energy Games",0.6],[0.2623,0.4112,"music","The Bus",4],[0.4678,0.8145,"stage","Nibiru Arena",6],[0.25,0.1085,"experience","Parc de distracții",1],[0.1237,0.227,"bar","Berăria Nibiru by Ursus",1.5],[0.589,0.4546,"experience","Nibiru Space Theatre",1],[0.2106,0.4704,"experience","Expo Reptile",1],[0.5602,0.4888,"music","Piațeta Nibiru",4],[0.3767,0.5151,"experience","Tiroliana Lidl",1],[0.6186,0.602,"stage","The Fool Stand-up Comedy",6],[0.3212,0.6329,"experience","Muzeul Planetelor",1],[0.6602,0.6724,"experience","Hype Play",1],[0.6136,0.1428,"toilets","Toalete",0.5],[0.0576,0.2178,"toilets","Toalete",0.5],[0.5534,0.727,"toilets","Toalete",0.5],[0.0839,0.2316,"bar","Bar",1.5],[0.1509,0.2316,"bar","Bar",1.5],[0.3093,0.1362,"bar","Bar",1.5],[0.3419,0.152,"bar","Bar",1.5],[0.6487,0.2053,"bar","Bar",1.5],[0.3525,0.254,"bar","Bar",1.5],[0.7267,0.3263,"bar","Bar",1.5],[0.328,0.3974,"bar","Bar",1.5],[0.3864,0.4493,"bar","Bar",1.5],[0.7606,0.4697,"bar","Bar",1.5],[0.6831,0.5013,"bar","Bar",1.5],[0.578,0.5697,"bar","Bar",1.5],[0.6602,0.5605,"bar","Bar",1.5],[0.372,0.6,"bar","Bar",1.5],[0.739,0.5947,"bar","Bar",1.5],[0.4013,0.6855,"bar","Bar",1.5],[0.5377,0.7928,"bar","Bar",1.5],[0.2784,0.1099,"bar","Bar",1.5],[0.3521,0.2895,"sport","Teren de basket by BT",0.6],[0.3958,0.2921,"sport","Terenuri de padel by Lidl",0.6],[0.3263,0.154,"music","Domeniile Mitroi",4],[0.225,0.3322,"experience","Roata panoramică",1],[0.6585,0.4349,"experience","Internet café: Aryo Gaming /",1],[0.6869,0.4599,"experience","Soundwaves Tattoo",1],[0.6267,0.3737,"bar","Bar",1.5],[0.4928,0.3421,"music","Eclipse Music Spot",4],[0.5538,0.3882,"experience","Codițe Afro by Nazra",1],[0.3695,0.148,"food","Pizza Vibe",0.6],[0.3873,0.148,"food","Nikos Greek Taverna",0.6],[0.4093,0.148,"food","Burgr Factory",0.6],[0.4517,0.148,"food","August Rumenit",0.6],[0.4712,0.148,"food","Splendid Chicken",0.6],[0.4928,0.148,"food","Cartofisserie",0.6],[0.5131,0.148,"food","La Mici",0.6],[0.5398,0.148,"food","Treevi & Bao House",0.6],[0.5623,0.148,"food","The Food Story",0.6],[0.0932,0.1664,"food","Cartofisserie",0.6],[0.0932,0.2013,"food","Pizza Mafia",0.6],[0.4441,0.2296,"food","Trenta Pizza",0.6],[0.2979,0.2368,"food","Famous Waffles",0.6],[0.3377,0.2454,"cafe","KAF",0.6],[0.5758,0.2967,"cafe","Daiana Dines",0.6],[0.6246,0.3033,"food","Reina",0.6],[0.5619,0.3355,"cafe","Tanz",0.6],[0.653,0.3579,"food","American Ice Cream",0.6],[0.4691,0.3816,"cafe","Domeniile Ostrov",0.6],[0.6585,0.3816,"food","Meat Inc",0.6],[0.5479,0.4039,"food","Transalpina",0.6],[0.6784,0.4112,"food","Pokka Churros",0.6],[0.6462,0.5237,"food","Vitium Burgers",0.6],[0.2441,0.1546,"food","Galactic Popcorn",0.6],[0.4839,0.3085,"cafe","5 to Go",0.6],[0.5034,0.3046,"food","Burgerini",0.6],[0.5174,0.298,"food","Dabo",0.6],[0.5864,0.2908,"cafe","5 to Go",0.6],[0.4848,0.3296,"cafe","Altos Bar",0.6],[0.6424,0.3336,"food","Texas BBQ",0.6],[0.45,0.3967,"food","Japanos",0.6],[0.525,0.4039,"food","Ikaria",0.6],[0.5373,0.4039,"food","Le Jambon",0.6],[0.6682,0.3954,"food","Panadrino",0.6],[0.6597,0.4658,"food","Buzz Over",0.6],[0.6597,0.4822,"food","Ruby",0.6],[0.6314,0.5355,"food","Boutique Sweet",0.6],[0.2746,0.2434,"food","American Ice Cream",0.6],[0.2856,0.2434,"food","Eat Here Donuts",0.6],[0.4708,0.2382,"food","Shaormeria Băneasa",0.6],[0.5788,0.2783,"food","Famous Waffles",0.6],[0.5966,0.2855,"food","Canoleria",0.6],[0.5593,0.3099,"food","Taco Bell",0.6],[0.3936,0.3329,"food","Pizza Mafia",0.6],[0.4555,0.4118,"food","Gold Baklava",0.6],[0.5593,0.4105,"food","Krust",0.6],[0.6822,0.4349,"food","Eat Here Donuts",0.6],[0.6068,0.298,"food","Macaroni",0.6],[0.5331,0.3151,"food","KFC",0.6],[0.6275,0.329,"food","Bulevard Doner",0.6],[0.4356,0.4,"cafe","5 to Go",0.6],[0.4674,0.4026,"food","Sombrero",0.6],[0.6424,0.4335,"cafe","Pick Up Coffee",0.6],[0.6818,0.4783,"food","Lotto",0.6],[0.6725,0.5178,"food","Dooz",0.6],[0.6356,0.5533,"food","La Balci",0.6],[0.5835,0.1474,"food","Sea You Noodles",0.6],[0.1106,0.1559,"food","Plescavita",0.6],[0.3835,0.2414,"food","Dominos",0.6],[0.4411,0.2618,"cafe","Book Zone + Cafenea",0.6],[0.6424,0.4145,"food","Vafe Obraznice",0.6],[0.6547,0.4099,"food","Pure Vibe",0.6],[0.6686,0.4533,"food","Kranz",0.6],[0.7453,0.6697,"medic","Caravana cu medici",0],[0.3962,0.7974,"bar","Bar",1.5],[0.0517,0.375,"medic","Spital",0],[0.0322,0.0362,"entrance","Acces rapid",1],[0.6814,0.1421,"medic","Caravana cu medici",0],[0.8059,0.9204,"entrance","Acces rapid",1]];
  const SIGMA = { stage: 32, music: 22, bar: 9, food: 8, experience: 14, toilets: 6, entrance: 12, cafe: 8, sport: 12 };

  // Every place in venue.json: [id, x fraction, y fraction, type, name]
  const PLACES = [["loc-B", 0.7322, 0.19605, "stage", "Nibiru Central Stage"], ["loc-Q", 0.11271, 0.41382, "sport", "Roller rink by Energy Games"], ["loc-T", 0.26229, 0.41118, "music", "The Bus"], ["loc-A", 0.4678, 0.81447, "stage", "Nibiru Arena"], ["loc-F", 0.25, 0.10855, "experience", "Parc de distracții"], ["loc-C", 0.12373, 0.22697, "bar", "Berăria Nibiru by Ursus"], ["loc-I", 0.58898, 0.45461, "experience", "Nibiru Space Theatre"], ["loc-L", 0.21059, 0.47039, "experience", "Expo Reptile"], ["loc-V", 0.56017, 0.48882, "music", "Piațeta Nibiru"], ["loc-J", 0.37669, 0.51513, "experience", "Tiroliana Lidl"], ["loc-D", 0.61864, 0.60197, "stage", "The Fool Stand-up Comedy"], ["loc-G", 0.32119, 0.63289, "experience", "Muzeul Planetelor"], ["loc-E", 0.66017, 0.67237, "experience", "Hype Play"], ["wc", 0.61356, 0.14276, "toilets", "Toalete"], ["wc-2", 0.05763, 0.21776, "toilets", "Toalete"], ["wc-3", 0.55339, 0.72697, "toilets", "Toalete"], ["bar", 0.0839, 0.23158, "bar", "Bar"], ["bar-2", 0.15085, 0.23158, "bar", "Bar"], ["bar-3", 0.30932, 0.13618, "bar", "Bar"], ["bar-4", 0.34195, 0.15197, "bar", "Bar"], ["bar-5", 0.64873, 0.20526, "bar", "Bar"], ["bar-6", 0.35254, 0.25395, "bar", "Bar"], ["bar-7", 0.72669, 0.32632, "bar", "Bar"], ["bar-8", 0.32797, 0.39737, "bar", "Bar"], ["bar-9", 0.38644, 0.44934, "bar", "Bar"], ["bar-10", 0.76059, 0.46974, "bar", "Bar"], ["bar-11", 0.68305, 0.50132, "bar", "Bar"], ["bar-12", 0.57797, 0.56974, "bar", "Bar"], ["bar-13", 0.66017, 0.56053, "bar", "Bar"], ["bar-14", 0.37203, 0.6, "bar", "Bar"], ["bar-15", 0.73898, 0.59474, "bar", "Bar"], ["bar-16", 0.40127, 0.68553, "bar", "Bar"], ["bar-17", 0.53771, 0.79276, "bar", "Bar"], ["bar-18", 0.27839, 0.10987, "bar", "Bar"], ["loc-O", 0.35212, 0.28947, "sport", "Teren de basket by BT"], ["loc-P", 0.39576, 0.29211, "sport", "Terenuri de padel by Lidl"], ["partner-E", 0.78898, 0.3, "partner", "Magazin Lidl"], ["partner-T", 0.40085, 0.52434, "partner", "Stay Fit"], ["loc-S", 0.32627, 0.15395, "music", "Domeniile Mitroi"], ["partner-U", 0.24958, 0.25592, "partner", "Red Bull"], ["partner-A", 0.31822, 0.24671, "partner", "Ursus Cooler"], ["partner-J", 0.22288, 0.26974, "partner", "eMAG"], ["partner-R", 0.31229, 0.28487, "partner", "Head & Shoulders + Old Spice"], ["partner-K", 0.21441, 0.29737, "partner", "Essence"], ["partner-L", 0.23686, 0.29145, "partner", "Sprite"], ["spot-I", 0.1589, 0.34211, "partner", "Partener I"], ["partner-O", 0.28517, 0.33947, "partner", "Bumbu"], ["partner-H", 0.30763, 0.34408, "partner", "BT"], ["partner-F", 0.15381, 0.38882, "partner", "Coca-Cola"], ["partner-C", 0.7589, 0.43289, "partner", "Ursus Remix"], ["partner-S", 0.39492, 0.49342, "partner", "Jägermeister"], ["partner-U-2", 0.75847, 0.49737, "partner", "Red Bull"], ["partner-V", 0.57881, 0.52895, "partner", "Kent"], ["partner-U-3", 0.39788, 0.58816, "partner", "Red Bull"], ["partner-G", 0.39068, 0.73816, "partner", "Glo Hilo Join the Circle"], ["partner-M", 0.26653, 0.31053, "partner", "Bump App"], ["partner-N", 0.25466, 0.33355, "partner", "Takis"], ["partner-D", 0.28263, 0.37829, "partner", "Lidl"], ["partner-H-2", 0.2178, 0.40526, "partner", "BT"], ["spot-W", 0.15975, 0.4375, "partner", "Partener W"], ["partner-B", 0.36737, 0.24934, "partner", "Ursus Sports Bar"], ["partner-Q", 0.29195, 0.26776, "partner", "Velo"], ["loc-H", 0.225, 0.33224, "experience", "Roata panoramică"], ["loc-K", 0.65847, 0.43487, "experience", "Internet café: Aryo Gaming / No Name Lounge"], ["loc-M", 0.68686, 0.45987, "experience", "Soundwaves Tattoo"], ["bar-19", 0.62669, 0.37368, "bar", "Bar"], ["loc-R", 0.4928, 0.34211, "music", "Eclipse Music Spot"], ["partner-Y", 0.61186, 0.32697, "partner", "Promotori"], ["loc-N", 0.55381, 0.38816, "experience", "Codițe Afro by Nazra"], ["food-4", 0.36949, 0.14803, "food", "Pizza Vibe"], ["food-5", 0.38729, 0.14803, "food", "Nikos Greek Taverna"], ["food-6", 0.40932, 0.14803, "food", "Burgr Factory"], ["food-7", 0.45169, 0.14803, "food", "August Rumenit"], ["food-8", 0.47119, 0.14803, "food", "Splendid Chicken"], ["food-9", 0.4928, 0.14803, "food", "Cartofisserie"], ["food-10", 0.51314, 0.14803, "food", "La Mici"], ["food-11", 0.53983, 0.14803, "food", "Treevi & Bao House"], ["food-12", 0.56229, 0.14803, "food", "The Food Story"], ["food-9-2", 0.09322, 0.16645, "food", "Cartofisserie"], ["food-17", 0.09322, 0.20132, "food", "Pizza Mafia"], ["food-15", 0.44407, 0.22961, "food", "Trenta Pizza"], ["food-3", 0.29788, 0.23684, "food", "Famous Waffles"], ["cafe-52", 0.33771, 0.24539, "cafe", "KAF"], ["cafe-53", 0.57585, 0.29671, "cafe", "Daiana Dines"], ["food-24", 0.62458, 0.30329, "food", "Reina"], ["cafe-51", 0.56186, 0.33553, "cafe", "Tanz"], ["food-1", 0.65297, 0.35789, "food", "American Ice Cream"], ["cafe-55", 0.46907, 0.38158, "cafe", "Domeniile Ostrov"], ["food-27", 0.65847, 0.38158, "food", "Meat Inc"], ["food-46", 0.54788, 0.40395, "food", "Transalpina"], ["food-31", 0.67839, 0.41118, "food", "Pokka Churros"], ["food-37", 0.64619, 0.52368, "food", "Vitium Burgers"], ["food-40", 0.24407, 0.15461, "food", "Galactic Popcorn"], ["cafe-49", 0.4839, 0.30855, "cafe", "5 to Go"], ["food-18", 0.50339, 0.30461, "food", "Burgerini"], ["food-19", 0.51737, 0.29803, "food", "Dabo"], ["cafe-49-2", 0.58644, 0.29079, "cafe", "5 to Go"], ["cafe-56", 0.48475, 0.32961, "cafe", "Altos Bar"], ["food-26", 0.64237, 0.33355, "food", "Texas BBQ"], ["food-41", 0.45, 0.39671, "food", "Japanos"], ["food-44", 0.525, 0.40395, "food", "Ikaria"], ["food-45", 0.53729, 0.40395, "food", "Le Jambon"], ["food-28", 0.66822, 0.39539, "food", "Panadrino"], ["food-32", 0.65975, 0.46579, "food", "Buzz Over"], ["food-33", 0.65975, 0.48224, "food", "Ruby"], ["food-38", 0.63136, 0.53553, "food", "Boutique Sweet"], ["food-1-2", 0.27458, 0.24342, "food", "American Ice Cream"], ["food-2", 0.28559, 0.24342, "food", "Eat Here Donuts"], ["fashion-1", 0.40339, 0.24737, "fashion", "Porc"], ["food-16", 0.47076, 0.23816, "food", "Shaormeria Băneasa"], ["food-3-2", 0.57881, 0.27829, "food", "Famous Waffles"], ["food-22", 0.59661, 0.28553, "food", "Canoleria"], ["food-21", 0.55932, 0.30987, "food", "Taco Bell"], ["food-17-2", 0.39364, 0.33289, "food", "Pizza Mafia"], ["fashion-7", 0.4572, 0.37697, "fashion", "Ice Concept"], ["food-42", 0.45551, 0.41184, "food", "Gold Baklava"], ["food-47", 0.55932, 0.41053, "food", "Krust"], ["food-2-2", 0.6822, 0.43487, "food", "Eat Here Donuts"], ["fashion-4", 0.68644, 0.52434, "fashion", "Made by Society"], ["fashion-5", 0.75932, 0.54342, "fashion", "Noriel"], ["food-23", 0.60678, 0.29803, "food", "Macaroni"], ["food-20", 0.53305, 0.31513, "food", "KFC"], ["fashion-3", 0.5911, 0.31447, "fashion", "Neovista"], ["food-25", 0.62754, 0.32895, "food", "Bulevard Doner"], ["fashion-6", 0.44492, 0.37763, "fashion", "Young Rich White"], ["fashion-14", 0.52331, 0.38618, "fashion", "FDA"], ["cafe-49-3", 0.43559, 0.4, "cafe", "5 to Go"], ["food-43", 0.46737, 0.40263, "food", "Sombrero"], ["cafe-50", 0.64237, 0.43355, "cafe", "Pick Up Coffee"], ["food-35", 0.68178, 0.47829, "food", "Lotto"], ["food-36", 0.67246, 0.51776, "food", "Dooz"], ["food-39", 0.63559, 0.55329, "food", "La Balci"], ["fashion-11", 0.50297, 0.37763, "fashion", "Signature by G"], ["food-13", 0.58347, 0.14737, "food", "Sea You Noodles"], ["food-48", 0.11059, 0.15592, "food", "Plescavita"], ["food-14", 0.38347, 0.24145, "food", "Dominos"], ["cafe-54", 0.4411, 0.26184, "cafe", "Book Zone + Cafenea"], ["fashion-2", 0.36483, 0.33618, "fashion", "Bogas"], ["fashion-25", 0.50339, 0.33816, "fashion", "Barner"], ["fashion-23", 0.52246, 0.33947, "fashion", "Art Area"], ["fashion-22", 0.5322, 0.33816, "fashion", "Dahlia"], ["fashion-21", 0.54195, 0.33882, "fashion", "Miniso"], ["fashion-27", 0.55169, 0.33816, "fashion", "Miniso"], ["fashion-20", 0.57373, 0.33553, "fashion", "Hamza"], ["fashion-8", 0.47797, 0.37763, "fashion", "Eau Dubai"], ["fashion-10", 0.49492, 0.37697, "fashion", "Secret Fashion Society"], ["fashion-12", 0.51271, 0.38553, "fashion", "Modish"], ["fashion-13", 0.51864, 0.37039, "fashion", "Lainer"], ["fashion-15", 0.52966, 0.37105, "fashion", "Party Shop"], ["fashion-18", 0.56525, 0.38289, "fashion", "Waves"], ["fashion-19", 0.575, 0.38289, "fashion", "Girl Code"], ["food-29", 0.64237, 0.41447, "food", "Vafe Obraznice"], ["food-30", 0.65466, 0.40987, "food", "Pure Vibe"], ["food-34", 0.66864, 0.45329, "food", "Kranz"], ["medic", 0.74534, 0.66974, "medic", "Caravana cu medici"], ["fashion-24", 0.51314, 0.33289, "fashion", "Southside"], ["fashion-26", 0.49958, 0.35263, "fashion", "Grim"], ["fashion-9", 0.48686, 0.37763, "fashion", "Flash Art"], ["fashion-17", 0.5428, 0.38618, "fashion", "Maws Shop"], ["fashion-16", 0.53856, 0.37039, "fashion", "Urban Brands"], ["bar-20", 0.39619, 0.79737, "bar", "Bar"], ["hospital", 0.05169, 0.375, "medic", "Spital"], ["locker", 0.08432, 0.12368, "service", "Locker – Fanbox"], ["topup", 0.14831, 0.06316, "service", "Top-up"], ["entrance", 0.0322, 0.03618, "entrance", "Acces rapid"], ["topup-2", 0.40466, 0.60658, "service", "Top-up"], ["loveshop", 0.6428, 0.55461, "service", "Sex shop by Love Beach"], ["medic-2", 0.68136, 0.14211, "medic", "Caravana cu medici"], ["deposit", 0.77161, 0.34013, "service", "Sistem de garanție"], ["deposit-2", 0.83136, 0.34803, "service", "Sistem de garanție"], ["topup-3", 0.75763, 0.37697, "service", "Top-up"], ["topup-4", 0.72966, 0.68487, "service", "Top-up"], ["atm", 0.73136, 0.75, "service", "ATM"], ["checkin", 0.74364, 0.77829, "service", "Check-in"], ["mai", 0.75847, 0.82105, "service", "MAI"], ["entrance-2", 0.80593, 0.92039, "entrance", "Acces rapid"], ["locker-2", 0.72288, 0.95329, "service", "Locker – Fanbox"], ["tickets", 0.75847, 0.97368, "service", "Bilete"], ["vip", 0.38983, 0.76645, "service", "Zonă VIP"], ["vip-2", 0.54407, 0.75855, "service", "Zonă VIP"], ["atm-2", 0.20805, 0.15724, "service", "ATM"], ["mai-2", 0.13856, 0.14803, "service", "MAI"]];

  const ZONE_RADIUS_M = { stage: 45, camping: 40, music: 25, chill: 20, sport: 18, experience: 15, entrance: 15, fashion: 15,
    bar: 10, medic: 10, partner: 10, other: 10, toilets: 8, shop: 8, service: 8, food: 7, cafe: 7 };
  const CAPACITY = { stage: 2500, camping: 1500, music: 600, entrance: 400, bar: 300, chill: 300, experience: 200,
    food: 100, cafe: 100, sport: 100, partner: 100, toilets: 60, fashion: 60, shop: 60, service: 50, other: 50, medic: 30 };

  const clamp = (v, a, b) => v < a ? a : v > b ? b : v;
  function gauss(rnd) {
    let u = 0, v = 0; while (u === 0) u = rnd(); while (v === 0) v = rnd();
    return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v);
  }

  function makeSampler(boost) {
    const w = LM.map(l => Math.max(0, l[4] * (boost ? boost(l) : 1)));
    const total = w.reduce((s, x) => s + x, 0);
    function pick(rnd) {
      let r = rnd() * total;
      for (let k = 0; k < LM.length; k++) { r -= w[k]; if (w[k] > 0 && r <= 0) return LM[k]; }
      return LM.find((_, k) => w[k] > 0) || LM[0];
    }
    return function crowdPoint(rnd) {
      if (total > 0 && rnd() < 0.75) {
        const l = pick(rnd), s = SIGMA[l[2]] || 10;
        return [clamp(l[0] * WORLD_W + gauss(rnd) * s, 2, WORLD_W - 2), clamp(l[1] * WORLD_H + gauss(rnd) * s, 2, WORLD_H - 2)];
      }
      return [2 + rnd() * (WORLD_W - 4), 2 + rnd() * (WORLD_H - 4)];
    };
  }

  // Zone lookup on a 15 m grid of candidate places (the biggest zone radius is 45 m).
  const CELL = 15, GX = Math.ceil(WORLD_W / CELL), GY = Math.ceil(WORLD_H / CELL);
  const PX = PLACES.map(p => p[1] * WORLD_W), PY = PLACES.map(p => p[2] * WORLD_H);
  const PR = PLACES.map(p => ZONE_RADIUS_M[p[3]] || 10);
  const grid = Array.from({ length: GX * GY }, () => []);
  PLACES.forEach((p, i) => {
    const r = PR[i];
    for (let cy = Math.max(0, Math.floor((PY[i] - r) / CELL)); cy <= Math.min(GY - 1, Math.floor((PY[i] + r) / CELL)); cy++)
      for (let cx = Math.max(0, Math.floor((PX[i] - r) / CELL)); cx <= Math.min(GX - 1, Math.floor((PX[i] + r) / CELL)); cx++)
        grid[cx + cy * GX].push(i);
  });
  function zoneOf(x, y) {
    const cx = clamp(Math.floor(x / CELL), 0, GX - 1), cy = clamp(Math.floor(y / CELL), 0, GY - 1);
    let best = -1, bestD = Infinity;
    for (const i of grid[cx + cy * GX]) {          // ascending index: ties keep the lower one, like the app
      const d = Math.hypot(x - PX[i], y - PY[i]);
      if (d <= PR[i] && d < bestD) { best = i; bestD = d; }
    }
    return best;
  }


  // ---------------------------------------------------------------- festival day generator
  /*
   * festivalDay(opts): a realistic simulated day as one snapshot a minute, in the same shape as the
   * staff phone's GET /history (mesh/History.kt), with "source": "sim". For the dashboard's
   * SIMULATED source, the control room's ?sim mode and the end-of-day report.
   *
   *  opts.attendance  people at the peak (default 40,000)
   *  opts.dateStart   unix s of doors opening (default: today 16:00 local)
   *  opts.hours       how long the day runs (default 12: 16:00 -> 04:00)
   *  opts.lineup      [{ placeId, name, start: "HH:MM", end: "HH:MM", draw: 1..3 }] (default: placeholder sets)
   *  opts.sample      simulated people per minute before scaling (default 6000)
   *  opts.seed        same seed = same day (default 7)
   *
   * Model: attendance follows an evening curve; a stage pulls x(1 + draw) during a set and x0.35
   * between sets; in the 20 min after a set ends bars x1.8, food x1.5, toilets x2 (the rush).
   * A few SOS calls (more at the peak), answered in 1-5 min. When a bar sits under 30 % while
   * another is over 85 %, the control room sends a happy hour there (at most every 45 min) and
   * that bar pulls x1.7 for its 15 minutes, so the dashboard can show the lift.
   */
  const DEFAULT_LINEUP = [
    { placeId: "loc-B", name: "Opening DJ (placeholder)", start: "16:30", end: "18:00", draw: 0.5 },
    { placeId: "loc-B", name: "Act 2 (placeholder)", start: "19:00", end: "20:15", draw: 1.2 },
    { placeId: "loc-B", name: "Act 3 (placeholder)", start: "21:00", end: "22:15", draw: 1.8 },
    { placeId: "loc-B", name: "Headliner (placeholder)", start: "23:00", end: "00:30", draw: 3 },
    { placeId: "loc-B", name: "Closing set (placeholder)", start: "01:00", end: "03:00", draw: 1.5 },
    { placeId: "loc-A", name: "Arena act 1 (placeholder)", start: "18:00", end: "19:15", draw: 1 },
    { placeId: "loc-A", name: "Arena act 2 (placeholder)", start: "20:15", end: "21:30", draw: 1.6 },
    { placeId: "loc-A", name: "Arena headliner (placeholder)", start: "22:15", end: "23:30", draw: 2.4 },
    { placeId: "loc-A", name: "Arena late set (placeholder)", start: "00:30", end: "02:30", draw: 1.4 },
    { placeId: "loc-D", name: "Stand-up show 1 (placeholder)", start: "19:30", end: "20:30", draw: 1.2 },
    { placeId: "loc-D", name: "Stand-up show 2 (placeholder)", start: "21:30", end: "22:30", draw: 1.5 },
  ];

  const PASS_BY = new Set(["fashion", "partner", "service", "shop", "other"]);

  function mulberry32(a) {
    return function () { a |= 0; a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
  }

  function festivalDay(opts) {
    const o = Object.assign({ attendance: 40000, hours: 12, lineup: DEFAULT_LINEUP, sample: 6000, seed: 7 }, opts || {});
    const rnd = mulberry32(o.seed);
    if (!o.dateStart) { const d = new Date(); d.setHours(16, 0, 0, 0); o.dateStart = Math.floor(d / 1000); }
    const t0 = o.dateStart, minutes = Math.round(o.hours * 60);
    const startDay = new Date(t0 * 1000); startDay.setHours(0, 0, 0, 0);
    const at = (hhmm) => {                       // "HH:MM" -> unix s, after doors (00:30 = next day)
      const [h, m] = hhmm.split(":").map(Number);
      let t = Math.floor(startDay / 1000) + h * 3600 + m * 60;
      if (t < t0 - 3600) t += 86400;
      return t;
    };
    const sets = o.lineup.map((s) => ({ ...s, t1: at(s.start), t2: at(s.end) }));
    // LM attractor -> its place in venue.json: same type, nearest position (names repeat, e.g. "Bar")
    const placeOfLm = new Map();
    for (const l of LM) {
      let best = null, bd = 1e9;
      for (const p of PLACES) {
        if (p[3] !== l[2]) continue;
        const d = Math.hypot((p[1] - l[0]) * WORLD_W, (p[2] - l[1]) * WORLD_H);
        if (d < bd) { bd = d; best = p[0]; }
      }
      if (best && bd < 15) placeOfLm.set(l, best);
    }
    const typeOf = new Map(PLACES.map((p) => [p[0], p[3]]));
    const bars = PLACES.filter((p) => p[3] === "bar").map((p) => p[0]);

    // Evening attendance curve (fraction of the peak) over hours since doors.
    const curve = [[0, 0.05], [1, 0.2], [2, 0.38], [4, 0.7], [6, 0.95], [7, 1], [8.5, 1], [9.5, 0.75], [11, 0.35], [12, 0.05]];
    const frac = (h) => {
      for (let i = 1; i < curve.length; i++) if (h <= curve[i][0]) {
        const [a, fa] = curve[i - 1], [b, fb] = curve[i]; return fa + (fb - fa) * (h - a) / (b - a);
      }
      return 0;
    };

    const snaps = [], sos = [], offers = [];
    let lastOffer = -1e9, nextSosId = 1, sampler = null, samplerKey = "";
    let counts = new Map();
    for (let m = 0; m < minutes; m++) {
      const t = t0 + m * 60, h = m / 60;
      const onSite = Math.round(o.attendance * frac(h) * (0.97 + rnd() * 0.06));
      const liveSets = sets.filter((s) => t >= s.t1 && t < s.t2);
      const rush = sets.some((s) => t >= s.t2 && t < s.t2 + 1200);
      const promo = offers.find((x) => t >= x.sentAt && t < x.validUntil);
      const key = liveSets.map((s) => s.placeId + s.draw).join() + rush + (promo ? promo.placeId : "");
      if (key !== samplerKey || m % 5 === 0) {
        samplerKey = key;
        sampler = makeSampler((l) => {
          const id = placeOfLm.get(l), type = l[2];
          if (type === "stage" || (type === "music" && id)) {
            const live = liveSets.find((s) => s.placeId === id);
            if (type === "stage") return live ? 1 + live.draw : 0.35;
            return live ? 1 + live.draw : 1;
          }
          let k = 1;
          if (rush) k *= type === "bar" ? 1.8 : type === "food" ? 1.5 : type === "toilets" ? 2 : 1;
          if (promo && id === promo.placeId) k *= 1.7;
          return k;
        });
        // count a fresh sample of people into zones, scaled to who's on site
        counts = new Map();
        const n = o.sample;
        for (let i = 0; i < n; i++) {
          const [x, y] = sampler(rnd), z = zoneOf(x, y);
          if (z >= 0) counts.set(PLACES[z][0], (counts.get(PLACES[z][0]) || 0) + 1);
        }
      }
      const scale = onSite / o.sample;
      const places = [];
      for (const [id, c] of counts) {
        // Stands nobody heads for (shops, fashion, partners, services) mostly catch passers-by in
        // their zone circle: count a third of them, which keeps them near their real capacity.
        const passing = PASS_BY.has(typeOf.get(id)) ? 0.35 : 1;
        // Places fill up: counts bend towards ~110 % of capacity instead of growing without limit
        // (people stop squeezing in and spread to the next spot).
        const raw = c * scale * passing * (0.95 + rnd() * 0.1), cap = 1.1 * (CAPACITY[typeOf.get(id)] || 100);
        const people = Math.round(raw / Math.pow(1 + Math.pow(raw / cap, 4), 0.25));
        if (people >= 2) places.push({ placeId: id, people, updatedAt: t - Math.floor(rnd() * 45) });
      }
      places.sort((a, b) => b.people - a.people);

      // SOS: about 1.5 per hour per 40k people at the peak
      if (rnd() < 1.5 / 60 * (onSite / 40000)) {
        const p = places[Math.floor(Math.pow(rnd(), 2) * Math.min(places.length, 30))];
        if (p) {
          const received = t + 5 + Math.floor(rnd() * 35);
          sos.push({ msgId: String(-(nextSosId++ * 7919)), placeId: p.placeId, sentAt: t, receivedAt: received,
            comingAt: received + 60 + Math.floor(rnd() * 240), hops: 1 + Math.floor(rnd() * 6) });
        }
      }
      // Promo: the emptiest bar while another is packed
      if (t - lastOffer > 2700 && bars.length > 1) {
        const fill = bars.map((id) => ({ id, f: (places.find((p) => p.placeId === id)?.people || 0) / CAPACITY.bar }));
        const hi = Math.max(...fill.map((x) => x.f)), lo = fill.reduce((a, b) => (b.f < a.f ? b : a));
        if (hi > 0.85 && lo.f < 0.3) {
          let name = PLACES.find((p) => p[0] === lo.id)?.[4] || lo.id;
          if (name === "Bar") name += " " + ((lo.id.match(/-(\d+)$/) || [, "1"])[1]);   // same numbering as the dashboard
          offers.push({ id: String(t), kind: "OFFER", title: ("Happy hour at " + name).slice(0, 40), placeId: lo.id, sentAt: t, validUntil: t + 900 });
          lastOffer = t;
        }
      }
      snaps.push({
        t, source: "sim", siteTotal: onSite, places,
        sos: sos.filter((s) => s.sentAt >= t - 6 * 3600).map((s) => ({ ...s, receivedAt: s.receivedAt <= t ? s.receivedAt : null,
          comingAt: s.comingAt <= t ? s.comingAt : null, status: s.comingAt <= t ? "COMING" : "DELIVERED" })),
        offers: offers.filter((x) => t < x.validUntil),
        mesh: { neighbours: 4, sent: 0, relayed: 0, dropped: 0, oldestPlaceAgeS: 45 },
      });
    }
    return { snapshots: snaps, lineup: sets.map(({ t1, t2, ...s }) => ({ ...s, startT: t1, endT: t2 })), offers, sos };
  }

  const crowdPoint = makeSampler(null);
  g.FestCrowdModel = { WORLD_W, WORLD_H, CROP, LM, SIGMA, PLACES, ZONE_RADIUS_M, CAPACITY, gauss, makeSampler, crowdPoint, zoneOf, festivalDay, DEFAULT_LINEUP };
})(typeof window !== "undefined" ? window : globalThis);
