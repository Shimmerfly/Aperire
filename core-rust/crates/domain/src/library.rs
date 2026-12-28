use regex::Regex;
use std::cmp::Ordering;
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

const MAX_ROMAN_NUMERAL_VALUE: u32 = 39;
const SMALL_DIGIT_UNIT_TEN: u64 = 10;
const SMALL_DIGIT_UNIT_HUNDRED: u64 = 100;
const SMALL_DIGIT_UNIT_THOUSAND: u64 = 1_000;
const LARGE_UNIT_TEN_THOUSAND: u64 = 10_000;

const VOLUME_PREFIX_QUANTIFIERS: &str = "卷册冊部篇集话話回章辑輯季";
const VOLUME_SUFFIX_QUANTIFIERS: &str = "卷册冊部篇集话話回章辑輯季";
const ORDER_WORD_QUANTIFIERS: &str = "卷册冊部篇集编編";
const OPENING_BRACKETS: &[char] = &['(', '[', '【', '〔', '〈', '《', '「', '『'];
const CLOSING_BRACKETS: &[char] = &[')', ']', '】', '〕', '〉', '》', '」', '』'];
const SEPARATOR_CHARS: &str = " \t\n\r-_·•:：/\\|.,，。、";
const ROMAN_FOLLOW_DELIMITERS: &str = ":：-_—–/卷册冊部篇集话話回章辑輯季";
const ROMAN_PREFIX_KEYWORDS: &[&str] = &[
    "vol", "volume", "part", "book", "act", "no", "chapter", "ch", "ep",
];

static CREATOR_ROLE_PREFIX_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^(?:作者|原著|原作|著|文)\s*[:：]\s*").unwrap());
static CREATOR_ROLE_BRACKET_SUFFIX_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\s*[(\[【（](?:著|作|作者|原作|原著|文)[)\]】）]\s*$").unwrap());
static CREATOR_ROLE_TRAILING_SUFFIX_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\s+著$").unwrap());

// Complete BMP 1:1 CJK traditional/Japanese-variant fold table (strictly ascending Unicode code points).
const FOLD_FROM_STR: &str = concat!(
    "㑳㘚㠏㥮㩜㩳䃮䊷䋙䋻䝼䥑䬗䯀䰾䱽䲁䲘䴉䶧丟両並乾亀亂亙亜亞仏仮伝佇佈佔併來侖価侶侷俁係俔俠俬俱倀倂倆倈倉個們倖倣倫倹偉側偵偽傑傖傘備傢傭傯傳傴債傷傾僂僅僇僉僑僕",
    "僞僥僨僱價儀儂億儈儉儐儔儕儘償優儲儷儸儺儻儼兇兌兎児兒兗內兩円冊冨冪凈凍凜処凱別刪剄則剋剎剗剛剝剣剤剮剰剴創剷劃劇劉劊劌劍劏劑劚労勁動勗務勛勝勞勢勧勩勱勲勳勵勸",
    "勻匭匯匱區協単卹卻厙厠厭厲厳厴參叄叢吒吢吳吶呂呉呑咷咼員唄唚唸問啓啞啟啢喎喚喨喪喫喬單喲営嗆嗇嗊嗎嗚嗩嗶嘆嘍嘔嘖嘗嘜嘩嘮嘯嘰嘵嘸嘽噓噚噝噠噥噦噯噲噴噸噹嚀嚇嚌嚐",
    "嚕嚙嚥嚦嚨嚮嚲嚳嚴嚶囀囁囂囅囈囉囍囑囓団囪囲図圇國圍圏園圓圖團圧垵埡埰執堅堊堖堝堯報場塁塊塋塏塒塗塚塢塤塩塵塹墊増墜墮墳墶墻墾壇壊壋壎壓壘壙壚壜壞壟壠壢壩壪壯売",
    "壷壺壼壽変夠夢夥夾奐奧奨奩奪奬奮奼妝姊姍姦姪姫娛娯婁婦婭媧媯媼媽嫋嫗嫵嫻嫿嬀嬃嬈嬋嬌嬙嬝嬡嬤嬪嬰嬸孃孌孫學孿実宮寢實寧審寫寬寵寶対専尅將專尋對導尭尷屆屍屓屜屢層",
    "屨屬岡峯峴島峽崍崑崗崙崢崬嵐嵜嶁嶄嶇嶋嶌嶔嶗嶠嶢嶧嶨嶮嶴嶸嶺嶼嶽巋巒巔巖巰巻帥師帯帰帳帶幀幃幗幘幟幣幫幬幹幾庁広庫廁廂廃廄廈廎廚廝廟廠廡廢廣廩廬廳廻弒弔弳張強弾",
    "彆彈彌彎彙彞彠彥彿後徑従從徠復徬徳徴徵徹応恆恥恵悅悞悩悪悳悵悶悽惡惱惲惻愛愜愨愴愷愼愾慄慇態慍慘慚慟慣慤慪慫慮慳慶慼慾憂憊憐憑憒憖憚憤憫憮憲憶懃懇應懌懍懐懞懟懣",
    "懨懮懲懶懷懸懺懼懾戀戇戔戦戧戩戯戰戱戲戶戸戻払抜択拋拠拡挙挩挾挿捨捫捲掃掄掗掙掛採掲揀揚換揮揺搆損搖搗搥搧搨搵搶搾摀摂摑摜摟摯摳摶摺摻撃撈撏撐撓撚撝撟撢撣撥撫撲",
    "撳撻撾撿擁擄擇擊擋擓擔據擠擣擬擯擰擱擲擴擷擺擻擼擾攄攆攏攔攖攙攛攜攝攢攣攤攪攬敇敍敗敘敵數斂斃斆斉斎斕斬斷於旣昇時晉晝晩暁暈暉暘暢暦暫暱曄曆曇曉曏曖曠曨曬書曽會",
    "朧東枒柵栁栄桜桟桺桿梔梘條梟梲棄棖棗棟棡棧棲棶椏検楊楓楨業極楽榖榪榮榲榿槇構槍槓槖様槤槧槨槳樁樂樅樑樓標樞樣権樸樹樺橈橋機橢橫檁檉檔檜檝檟檢檣檮檯檳檸檻櫃櫓櫚櫛",
    "櫝櫞櫟櫥櫧櫨櫪櫫櫬櫱櫳櫸櫺櫻欄權欏欒欖欞欵欽歎歐歓歛歟歡歩歯歲歴歷歸歿殘殞殤殨殫殮殯殰殲殺殻殼毀毆毎毬毿氂氈氌気氣氫氬氳氷氹氾汎汙決沍沒沖沢況洩洶浄浜浹涇涙涼淒",
    "淚淥淨淪淵淶淺渇済渉渋渕渙減渢渦測渾湊湞湧湯満溈準溝溫溮溳溼滄滅滌滎滝滬滯滲滷滸滻滾滿漁漊漚漢漣漬漲漵漸漿潁潑潔潙潛潟潤潯潰潷潿澀澆澇澐澗澠澤澦澩澮澱濁濃濕濘濚",
    "濜濟濤濫濬濰濱濺濼濾瀂瀅瀆瀇瀉瀋瀏瀕瀘瀝瀟瀠瀦瀧瀨瀬瀰瀲瀾灃灄灑灕灘灝灠灣灤灧災為烏烴焔無焼煉煒煕煙煢煥煩煬煱熅熒熗熱熲熾燁燄燈燉燐燒燙燜營燦燬燭燴燶燻燼燾燿爍",
    "爐爛爭爲爺爾牀牆牋牘牽犖犠犢犧狀狹狽猙猟猶猻獁獃獄獅獎獣獨獪獫獮獰獱獲獵獷獸獺獻獼玀現琺琿瑋瑒瑣瑤瑩瑪瑯瑲璉璡璣璦璫環璵璽瓊瓏瓔瓚甁甌甕產産畝畢畫異畳當疇疊痀痙",
    "痠痩痾瘂瘋瘍瘓瘞瘡瘧瘮瘲瘺瘻療癆癇癉癒癘癟癡癢癤癥癧癩癬癭癮癰癱癲発發皁皚皰皸皺盃盜盞盡監盤盧盪県眞眥眾睏睜睞睪瞇瞘瞜瞞瞭瞶瞼矓矚矯砕砲硏硜硤硨硯碩碭碸確碼磑磚",
    "磣磧磯磽磾礄礆礎礙礡礦礪礫礬礮礱祐祕祿禍禎禕禡禦禪禮禰禱禿秈稅稈稏稜稟種稱穀穂穇穌積穎穏穠穡穢穩穫穭窓窩窪窮窯窵窶窺竄竅竇竈竊竜竝竪競筆筍筧筴箇箋箎箏箝節範築篋",
    "篔篠篤篩篭篳簀簆簍簞簡簣簫簷簹簽簾籃籌籐籙籛籜籟籠籤籩籪籬籮籲粋粛粧粵糝糞糧糰糲糴糶糸糹糾紀紂約紅紆紇紈紉紋納紐紓純紕紖紗紘紙級紛紜紝紡紬紮細紱紲紳紵紹紺紼紿絀",
    "終絃組絅絆経絎結絕絛絝絞絡絢給絨絰統絲絳絵絶絹綁綃綆綈綉綌綏綐綑經継続綜綞綠綢綣綫綬維綯綰綱網綳綴綵綸綹綺綻綽綾綿緄緇緊緋総緑緒緓緔緗緘緙線緝緞締緡緣緦編緩緬緯",
    "緱緲練緶緹緻縁縄縈縉縊縋縐縑縕縗縛縝縞縟縣縦縧縫縭縮縱縲縳縴縵縶縷縹總績繃繅繆繊繋繒織繕繚繞繡繢繩繪繫繭繮繯繰繳繸繹繼繽繾繿纈纊續纍纏纓纔纖纘纜缽罃罈罌罎罣罰罵",
    "罷羅羆羈羋羣羥羨義羶習翫翬翹翺翽耬耮聖聞聡聯聰聲聳聴聵聶職聹聽聾肅脅脈脛脣脫脳脹腎腖腡腦腫腳腸膃膕膚膞膠膩膽膾膿臉臍臏臓臘臚臟臠臢臥臨臺與興舉舊舖舗艙艤艦艫艱艶",
    "艷芸芻苧茲荊荘荳莊莖莢莧菓華菸萇萊萬萵葉葒著葤葦葯葷蒐蒓蒔蒞蒼蓀蓆蓋蓮蓯蓽蔔蔞蔣蔥蔦蔭蔴蔵蕁蕆蕎蕒蕓蕕蕘蕢蕩蕪蕭蕷薀薈薊薌薑薔薘薟薦薩薫薬薳薴薺藉藍藎藝藥藪藭藴",
    "藶藷藹藺蘀蘄蘆蘇蘊蘋蘚蘞蘢蘭蘺蘿虆處虛虜號虧虯蛍蛺蛻蜆蝋蝕蝟蝦蝨蝸蝿螄螞螢螮螻螿蟄蟈蟎蟣蟬蟯蟲蟶蟻蠅蠆蠍蠐蠑蠔蠟蠣蠧蠨蠱蠶蠻衆衊術衚衛衝袞袴裊裏補裝裡製複褌褘褲",
    "褳褸褻襇襏襖襝襠襤襪襬襯襲襴覈見覎規覓視覘覚覡覥覦覧親覬覯覲観覷覺覽覿觀觴觶觸訁訂訃計訊訌討訐訒訓訕訖託記訛訝訟訢訣訥訩訪設許訳訴訶診註証詁詆詎詐詒詔評詖詗詘詛",
    "詞詠詡詢詣試詩詫詬詭詮詰話該詳詵詼詿誄誅誆誇誌認誑誒誕誘誚語誠誡誣誤誥誦誨說説読誰課誶誹誼誾調諂諄談諉請諍諏諑諒論諗諛諜諝諞諡諢諤諦諧諫諭諮諱諳諶諷諸諺諼諾謀謁",
    "謂謄謅謊謎謐謔謖謗謙謚講謝謠謡謨謫謬謭謳謹謾譁譅證譎譏譖識譙譚譜譟譫譯議譲譴護譸譽譾讀讃變讋讌讎讒讓讕讖讚讜讞豈豊豎豐豔豬豶貍貓貙貝貞貟負財貢貧貨販貪貫責貯貰貲",
    "貳貴貶買貸貺費貼貽貿賀賁賂賃賄賅資賈賊賑賒賓賕賙賚賛賜賞賠賡賢賣賤賦賧質賫賬賭賰賴賵賸賺賻購賽賾贄贅贇贈贊贋贍贏贐贓贔贖贗贛贜赬趕趙趨趲跡跤跼踐踡踰踴蹌蹕蹟蹣蹤",
    "蹧蹺躂躉躊躋躍躑躒躓躕躚躡躥躦躪軀車軋軌軍軑軒軔軛軟転軤軫軲軸軹軺軻軼軽軾較輅輇輈載輊輒輓輔輕輛輜輝輞輟輥輦輩輪輬輯輳輸輻輾輿轀轂轄轅轆轉轍轎轔轝轟轡轢轤辦辭辮",
    "辯農辺迴逓逕這連週進遅遊運過達違遙遜遞遠適遯遲遷選遺遼邁還邇邉邊邏邐郟郵郷鄆鄉鄒鄔鄖鄧鄭鄰鄲鄴鄶鄺酇酈酔醃醖醜醞醤醫醬醱醸醼釀釁釃釅釈釋釐釒釓釔釕釗釘釙針釣釤釦",
    "釧釩釵釷釹釺鈀鈁鈃鈄鈈鈉鈍鈎鈐鈑鈒鈔鈕鈞鈣鈥鈦鈧鈮鈰鈳鈴鈷鈸鈹鈺鈽鈾鈿鉀鉄鉅鉈鉉鉋鉍鉑鉕鉗鉚鉛鉞鉢鉤鉦鉨鉬鉭鉱鉶鉸鉺鉻鉿銀銃銅銍銑銓銖銘銚銛銜銠銣銥銦銨銩銪銫銬",
    "銭銱銲銳銷銹銻銼鋁鋃鋅鋇鋌鋏鋒鋙鋝鋟鋣鋤鋥鋦鋨鋩鋪鋭鋮鋯鋰鋱鋳鋶鋸鋼錁錄錆錇錈錏錐錒錕錘錙錚錛錟錠錡錢錦錨錩錫錬錮錯録錳錶錸鍀鍁鍃鍆鍇鍈鍊鍋鍍鍔鍘鍚鍛鍠鍤鍥鍩鍬",
    "鍰鍵鍶鍺鍾鎂鎄鎇鎊鎌鎔鎖鎗鎘鎚鎛鎡鎢鎣鎦鎧鎩鎪鎬鎭鎮鎰鎲鎳鎵鎶鎸鎿鏃鏇鏈鏌鏍鏐鏑鏗鏘鏜鏝鏞鏟鏡鏢鏤鏨鏰鏵鏷鏹鏺鏽鐃鐋鐐鐒鐓鐔鐘鐙鐝鐠鐦鐧鐨鐫鐮鐯鐲鐳鐵鐶鐸鐺鐿鑄",
    "鑈鑊鑌鑑鑒鑔鑕鑞鑠鑣鑥鑭鑰鑱鑲鑷鑹鑼鑽鑾鑿钁長門閂閃閆閈閉開閌閎閏閑閒間閔閘閡関閣閥閧閨閩閫閬閭閱閲閶閹閻閼閽閾閿闃闆闇闈闊闋闌闍闐闒闓闔闕闖闘關闞闠闡闢闤闥阨",
    "阪陘陝陞陣陰陳陸険陽隄隉隊階隕際隠隨險隱隴隷隸隻雋雑雖雙雛雜雞離難雲電霊霑霢霧霽靂靄靆靈靉靑靚靜靦靨靷鞀鞏鞝鞽韁韃韉韋韌韍韓韙韜韞韮韻響頁頂頃項順頇須頊頌頎頏預",
    "頑頒頓頗領頜頡頤頦頬頭頮頰頲頴頷頸頹頻頼頽顆題額顎顏顒顓顔顕願顙顛類顢顥顧顫顬顯顰顱顳顴風颭颮颯颱颳颶颸颺颻颼飀飄飆飈飛飠飢飣飥飩飪飫飭飯飲飴飼飽飾飿餃餄餅餉養",
    "餌餎餏餑餒餓餕餖餘餚餛餜餞餠餡館餬餱餳餵餶餷餺餼餽餾餿饁饃饅饈饉饊饋饌饑饒饗饜饞饢馬馭馮馱馳馴馹駁駄駅駆駐駑駒駔駕駘駙駛駝駟駡駢駭駰駱駸駿騁騂騅騌騍騎騏騒験騖騙",
    "騤騧騨騫騭騮騰騶騷騸騾驀驁驂驃驄驅驊驌驍驏驕驗驚驛驟驢驤驥驦驪驫骯髏髒體髕髖髙髪髮鬀鬆鬍鬚鬢鬥鬧鬨鬩鬭鬮鬱鬹魎魘魚魛魢魨魯魴魷魺鮁鮃鮊鮋鮍鮎鮐鮑鮒鮓鮚鮜鮝鮞鮣鮦",
    "鮪鮫鮭鮮鮳鮶鮺鯀鯁鯇鯉鯊鯒鯔鯕鯖鯛鯝鯡鯢鯤鯧鯨鯪鯫鯰鯴鯷鯽鯿鰁鰂鰃鰆鰈鰉鰍鰏鰐鰒鰓鰜鰟鰠鰣鰥鰧鰨鰩鰭鰮鰱鰲鰳鰵鰷鰹鰺鰻鰼鰾鱂鱅鱈鱉鱒鱔鱖鱗鱘鱝鱟鱠鱣鱤鱧鱨鱭鱯鱷",
    "鱸鱺鳥鳧鳩鳬鳲鳳鳴鳶鳾鴆鴇鴉鴎鴒鴕鴛鴝鴞鴟鴣鴦鴨鴬鴯鴰鴴鴷鴻鴿鵁鵂鵃鵐鵑鵒鵓鵜鵝鵠鵡鵪鵬鵮鵯鵲鵷鵾鶄鶇鶉鶊鶏鶓鶖鶘鶚鶡鶥鶩鶪鶬鶯鶲鶴鶹鶺鶻鶼鷀鷁鷂鷄鷈鷊鷓鷖鷗鷙",
    "鷚鷥鷦鷫鷯鷲鷳鷸鷹鷺鷽鷿鸂鸇鸌鸏鸕鸘鸚鸛鸝鸞鹵鹹鹺鹼鹽麗麤麥麩麪麯麴麵麹麺麼麽黃黌黒點黨黲黴黶黷黽黿鼇鼈鼉鼕鼴齊齋齎齏齒齔齕齗齙齜齟齠齡齢齣齦齧齩齪齬齲齶齷龍龎",
    "龐龑龔龕龜塚﨑"
);

const FOLD_TO_STR: &str = concat!(
    "㑇㘎㟆㤘㨫㧐鿎䌶䌺䌾䞍鿏扬䯅鲃䲝鳚鳤鹮咬丢两并干龟乱亘亚亚佛假传伫布占并来仑价侣局俣系伣侠私具伥并俩俫仓个们幸仿伦俭伟侧侦伪杰伧伞备家佣偬传伛债伤倾偻仅戮佥侨仆",
    "伪侥偾雇价仪侬亿侩俭傧俦侪尽偿优储俪㑩傩傥俨凶兑兔儿儿兖内两圆册富幂净冻凛处凯别删刭则克刹刬刚剥剑剂剐剩剀创铲划剧刘刽刿剑㓥剂㔉劳劲动勖务勋胜劳势劝勚劢勋勋励劝",
    "匀匦汇匮区协单恤却厍厕厌厉严厣参叁丛咤吣吴呐吕吴吞啕呙员呗吣念问启哑启唡㖞唤亮丧吃乔单哟营呛啬唝吗呜唢哔叹喽呕啧尝唛哗唠啸叽哓呒啴嘘㖊咝哒哝哕嗳哙喷吨当咛吓哜尝",
    "噜啮咽呖咙向亸喾严嘤啭嗫嚣冁呓啰禧嘱啮团囱围图囵国围圈园圆图团压埯垭采执坚垩垴埚尧报场垒块茔垲埘涂冢坞埙盐尘堑垫增坠堕坟垯墙垦坛坏垱埙压垒圹垆坛坏垄垅坜坝塆壮卖",
    "壶壶壸寿变够梦伙夹奂奥奖奁夺奖奋姹妆姐姗奸侄姬娱娱娄妇娅娲妫媪妈袅妪妩娴婳妫媭娆婵娇嫱袅嫒嬷嫔婴婶娘娈孙学孪实宫寝实宁审写宽宠宝对专克将专寻对导尧尴届尸屃屉屡层",
    "屦属冈峰岘岛峡崃昆岗仑峥岽岚崎嵝崭岖岛岛嵚崂峤峣峄峃崄岙嵘岭屿岳岿峦巅岩巯卷帅师带归帐带帧帏帼帻帜币帮帱干几厅广库厕厢废厩厦庼厨厮庙厂庑废广廪庐厅回弑吊弪张强弹",
    "别弹弥弯汇彝彟彦佛后径从从徕复彷德征征彻应恒耻惠悦悮恼恶德怅闷凄恶恼恽恻爱惬悫怆恺慎忾栗殷态愠惨惭恸惯悫怄怂虑悭庆戚欲忧惫怜凭愦慭惮愤悯怃宪忆勤恳应怿懔怀蒙怼懑",
    "恹忧惩懒怀悬忏惧慑恋戆戋战戗戬戏战戏戏户户戾拂拔择抛据扩举捝挟插舍扪卷扫抡挜挣挂采揭拣扬换挥摇构损摇捣捶扇拓揾抢榨捂摄掴掼搂挚抠抟折掺击捞挦撑挠捻㧑挢掸掸拨抚扑",
    "揿挞挝捡拥掳择击挡㧟担据挤捣拟摈拧搁掷扩撷摆擞撸扰摅撵拢拦撄搀撺携摄攒挛摊搅揽敕叙败叙敌数敛毙敩齐斋斓斩断于既升时晋昼晚晓晕晖旸畅历暂昵晔历昙晓向暧旷昽晒书曾会",
    "胧东丫栅柳荣樱栈柳杆栀枧条枭棁弃枨枣栋㭎栈栖梾桠检杨枫桢业极乐谷杩荣榅桤槙构枪杠橐样梿椠椁桨桩乐枞梁楼标枢样权朴树桦桡桥机椭横檩柽档桧楫槚检樯梼台槟柠槛柜橹榈栉",
    "椟橼栎橱槠栌枥橥榇蘖栊榉棂樱栏权椤栾榄棂款钦叹欧欢敛欤欢步齿岁历历归殁残殒殇㱮殚殓殡㱩歼杀壳壳毁殴每球毵牦毡氇气气氢氩氲冰凼泛泛污决冱没冲泽况泄汹净滨浃泾泪凉凄",
    "泪渌净沦渊涞浅渴济涉涩渊涣减沨涡测浑凑浈涌汤满沩准沟温浉涢湿沧灭涤荥泷沪滞渗卤浒浐滚满渔溇沤汉涟渍涨溆渐浆颍泼洁沩潜泻润浔溃滗涠涩浇涝沄涧渑泽滪泶浍淀浊浓湿泞溁",
    "浕济涛滥浚潍滨溅泺滤澛滢渎㲿泻沈浏濒泸沥潇潆潴泷濑濑弥潋澜沣滠洒漓滩灏漤湾滦滟灾为乌烃焰无烧炼炜熙烟茕焕烦炀㶽煴荧炝热颎炽烨焰灯炖磷烧烫焖营灿毁烛烩㶶熏烬焘耀烁",
    "炉烂争为爷尔床墙笺牍牵荦牺犊牺状狭狈狰猎犹狲犸呆狱狮奖兽独狯猃狝狞㺍获猎犷兽獭献猕猡现珐珲玮玚琐瑶莹玛琅玱琏琎玑瑷珰环玙玺琼珑璎瓒瓶瓯瓮产产亩毕画异叠当畴叠佝痉",
    "酸瘦疴痖疯疡痪瘗疮疟瘆疭瘘瘘疗痨痫瘅愈疠瘪痴痒疖症疬癞癣瘿瘾痈瘫癫发发皂皑疱皲皱杯盗盏尽监盘卢荡县真眦众困睁睐睾眯眍䁖瞒了瞆睑眬瞩矫碎炮研硁硖砗砚硕砀砜确码硙砖",
    "碜碛矶硗䃅硚硷础碍礴矿砺砾矾炮砻佑秘禄祸祯祎祃御禅礼祢祷秃籼税秆䅉棱禀种称谷穗䅟稣积颖稳秾穑秽稳获稆窗窝洼穷窑窎窭窥窜窍窦灶窃龙并竖竞笔笋笕䇲个笺篪筝钳节范筑箧",
    "筼筱笃筛笼筚箦筘篓箪简篑箫檐筜签帘篮筹藤箓篯箨籁笼签笾簖篱箩吁粹肃妆粤糁粪粮团粝籴粜丝纟纠纪纣约红纡纥纨纫纹纳纽纾纯纰纼纱纮纸级纷纭纴纺䌷扎细绂绁绅纻绍绀绋绐绌",
    "终弦组䌹绊经绗结绝绦绔绞络绚给绒绖统丝绛绘绝绢绑绡绠绨绣绤绥䌼捆经继续综缍绿绸绻线绶维绹绾纲网绷缀彩纶绺绮绽绰绫绵绲缁紧绯总绿绪绬绱缃缄缂线缉缎缔缗缘缌编缓缅纬",
    "缑缈练缏缇致缘绳萦缙缢缒绉缣缊缞缚缜缟缛县纵绦缝缡缩纵缧䌸纤缦絷缕缥总绩绷缫缪纤系缯织缮缭绕绣缋绳绘系茧缰缳缲缴䍁绎继缤缱䍀缬纩续累缠缨才纤缵缆钵䓨坛罂坛挂罚骂",
    "罢罗罴羁芈群羟羡义膻习玩翚翘翱翙耧耢圣闻聪联聪声耸听聩聂职聍听聋肃胁脉胫唇脱脑胀肾胨脶脑肿脚肠腽腘肤䏝胶腻胆脍脓脸脐膑脏腊胪脏脔臜卧临台与兴举旧铺铺舱舣舰舻艰艳",
    "艳艺刍苎兹荆庄豆庄茎荚苋果华烟苌莱万莴叶荭着荮苇药荤搜莼莳莅苍荪席盖莲苁荜卜蒌蒋葱茑荫麻藏荨蒇荞荬艺莸荛蒉荡芜萧蓣蕰荟蓟芗姜蔷荙莶荐萨薰药䓕苎荠借蓝荩艺药薮䓖蕴",
    "苈薯蔼蔺萚蕲芦苏蕴苹藓蔹茏兰蓠萝蔂处虚虏号亏虬萤蛱蜕蚬蜡蚀猬虾虱蜗蝇蛳蚂萤䗖蝼螀蛰蝈螨虮蝉蛲虫蛏蚁蝇虿蝎蛴蝾蚝蜡蛎蠹蟏蛊蚕蛮众蔑术胡卫冲衮绔袅里补装里制复裈袆裤",
    "裢褛亵裥袯袄裣裆褴袜䙓衬袭襕核见觃规觅视觇觉觋觍觎览亲觊觏觐观觑觉览觌观觞觯触讠订讣计讯讧讨讦讱训讪讫托记讹讶讼䜣诀讷讻访设许译诉诃诊注证诂诋讵诈诒诏评诐诇诎诅",
    "词咏诩询诣试诗诧诟诡诠诘话该详诜诙诖诔诛诓夸志认诳诶诞诱诮语诚诫诬误诰诵诲说说读谁课谇诽谊訚调谄谆谈诿请诤诹诼谅论谂谀谍谞谝谥诨谔谛谐谏谕谘讳谙谌讽诸谚谖诺谋谒",
    "谓誊诌谎谜谧谑谡谤谦谥讲谢谣谣谟谪谬谫讴谨谩哗䜧证谲讥谮识谯谭谱噪谵译议让谴护诪誉谫读赞变詟䜩雠谗让谰谶赞谠谳岂丰竖丰艳猪豮狸猫䝙贝贞贠负财贡贫货贩贪贯责贮贳赀",
    "贰贵贬买贷贶费贴贻贸贺贲赂赁贿赅资贾贼赈赊宾赇赒赉赞赐赏赔赓贤卖贱赋赕质赍账赌䞐赖赗剩赚赙购赛赜贽赘赟赠赞赝赡赢赆赃赑赎赝赣赃赪赶赵趋趱迹交局践蜷逾踊跄跸迹蹒踪",
    "糟跷跶趸踌跻跃踯跞踬蹰跹蹑蹿躜躏躯车轧轨军轪轩轫轭软转轷轸轱轴轵轺轲轶轻轼较辂辁辀载轾辄挽辅轻辆辎辉辋辍辊辇辈轮辌辑辏输辐辗舆辒毂辖辕辘转辙轿辚舆轰辔轹轳办辞辫",
    "辩农边回递迳这连周进迟游运过达违遥逊递远适遁迟迁选遗辽迈还迩边边逻逦郏邮乡郓乡邹邬郧邓郑邻郸邺郐邝酂郦醉腌酝丑酝酱医酱酦酿宴酿衅酾酽释释厘钅钆钇钌钊钉钋针钓钐扣",
    "钏钒钗钍钕钎钯钫钘钭钚钠钝钩钤钣钑钞钮钧钙钬钛钪铌铈钶铃钴钹铍钰钸铀钿钾铁钜铊铉铇铋铂钷钳铆铅钺钵钩钲鿭钼钽矿铏铰铒铬铪银铳铜铚铣铨铢铭铫铦衔铑铷铱铟铵铥铕铯铐",
    "钱铞焊锐销锈锑锉铝锒锌钡铤铗锋铻锊锓铘锄锃锔锇铓铺锐铖锆锂铽铸锍锯钢锞录锖锫锩铔锥锕锟锤锱铮锛锬锭锜钱锦锚锠锡炼锢错录锰表铼锝锨锪钔锴锳炼锅镀锷铡钖锻锽锸锲锘锹",
    "锾键锶锗钟镁锿镅镑镰镕锁枪镉锤镈镃钨蓥镏铠铩锼镐镇镇镒镋镍镓鿔镌镎镞镟链镆镙镠镝铿锵镗镘镛铲镜镖镂錾镚铧镤镪䥽锈铙铴镣铹镦镡钟镫镢镨锎锏镄镌镰䦃镯镭铁镮铎铛镱铸",
    "鿭镬镔鉴鉴镲锧镴铄镳镥镧钥镵镶镊镩锣钻銮凿䦆长门闩闪闫闬闭开闶闳闰闲闲间闵闸阂关阁阀哄闺闽阃阆闾阅阅阊阉阎阏阍阈阌阒板暗闱阔阕阑阇阗阘闿阖阙闯斗关阚阓阐辟阛闼厄",
    "坂陉陕升阵阴陈陆险阳堤陧队阶陨际隐随险隐陇隶隶只隽杂虽双雏杂鸡离难云电灵沾霡雾霁雳霭叇灵叆青靓静腼靥纼鼗巩绱鞒缰鞑鞯韦韧韨韩韪韬韫韭韵响页顶顷项顺顸须顼颂颀颃预",
    "顽颁顿颇领颌颉颐颏颊头颒颊颋颕颔颈颓频赖颓颗题额颚颜颙颛颜显愿颡颠类颟颢顾颤颥显颦颅颞颧风飐飑飒台刮飓飔飏飖飕飗飘飙飚飞饣饥饤饦饨饪饫饬饭饮饴饲饱饰饳饺饸饼饷养",
    "饵饹饻饽馁饿馂饾余肴馄馃饯饼馅馆糊糇饧喂馉馇馎饩馈馏馊馌馍馒馐馑馓馈馔饥饶飨餍馋馕马驭冯驮驰驯驲驳驮驿驱驻驽驹驵驾骀驸驶驼驷骂骈骇骃骆骎骏骋骍骓骔骒骑骐骚验骛骗",
    "骙䯄驒骞骘骝腾驺骚骟骡蓦骜骖骠骢驱骅骕骁骣骄验惊驿骤驴骧骥骦骊骉肮髅脏体髌髋高发发剃松胡须鬓斗闹哄阋斗阄郁鬶魉魇鱼鱽鱾鲀鲁鲂鱿鲄鲅鲆鲌鲉鲏鲇鲐鲍鲋鲊鲒鲘鲞鲕䲟鲖",
    "鲔鲛鲑鲜鲓鲪鲝鲧鲠鲩鲤鲨鲬鲻鲯鲭鲷鲴鲱鲵鲲鲳鲸鲮鲰鲶鲺鳀鲫鳊鳈鲗鳂䲠鲽鳇鳅鲾鳄鳆鳃鳒鳑鳋鲥鳏䲢鳎鳐鳍鳁鲢鳌鳓鳘鲦鲣鲹鳗鳛鳔鳉鳙鳕鳖鳟鳝鳜鳞鲟鲼鲎鲙鳣鳡鳢鲿鲚鳠鳄",
    "鲈鲡鸟凫鸠凫鸤凤鸣鸢䴓鸩鸨鸦鸥鸰鸵鸳鸲鸮鸱鸪鸯鸭莺鸸鸹鸻䴕鸿鸽䴔鸺鸼鹀鹃鹆鹁鹈鹅鹄鹉鹌鹏鹐鹎鹊鹓鹍䴖鸫鹑鹒鸡鹋鹙鹕鹗鹖鹛鹜䴗鸧莺鹟鹤鹠鹡鹘鹣鹚鹢鹞鸡䴘鹝鹧鹥鸥鸷",
    "鹨鸶鹪鹔鹩鹫鹇鹬鹰鹭鸴䴙㶉鹯鹱鹲鸬鹴鹦鹳鹂鸾卤咸鹾碱盐丽粗麦麸面曲曲面曲面么么黄黉黑点党黪霉黡黩黾鼋鳌鳖鼍冬鼹齐斋赍齑齿龀龁龂龅龇龃龆龄龄出龈啮咬龊龉龋腭龌龙厐",
    "庞䶮龚龛龟冢崎"
);

static FOLD_TABLE: LazyLock<Vec<(char, char)>> = LazyLock::new(|| {
    FOLD_FROM_STR
        .chars()
        .zip(FOLD_TO_STR.chars())
        .collect()
});

#[inline]
fn lookup_folded_char(ch: char) -> char {
    let code = ch as u32;
    if !(0x3473..=0xFA11).contains(&code) {
        return ch;
    }
    let table = &*FOLD_TABLE;
    match table.binary_search_by_key(&ch, |&(from, _)| from) {
        Ok(idx) => table[idx].1,
        Err(_) => ch,
    }
}

pub fn fold_cjk_variants(text: &str) -> String {
    if text.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(text.len());
    for ch in text.chars() {
        out.push(lookup_folded_char(ch));
    }
    out
}

pub fn normalize_bookshelf_group_key(
    raw: &str,
    merge_cjk_variants: bool,
    strip_creator_roles: bool,
) -> String {
    let base: String = raw.nfkc().collect();
    let base = base.trim();
    if base.is_empty() {
        return String::new();
    }
    let cleaned = if strip_creator_roles {
        let stripped = strip_creator_role_decorations(base);
        if stripped.is_empty() {
            base.to_owned()
        } else {
            stripped
        }
    } else {
        base.to_owned()
    };
    let lowered = cleaned.to_lowercase();
    let compact = collapse_cjk_adjacent_whitespace(&lowered);
    if merge_cjk_variants {
        fold_cjk_variants(&compact)
    } else {
        compact
    }
}

fn strip_creator_role_decorations(text: &str) -> String {
    let s1 = CREATOR_ROLE_PREFIX_RE.replace(text, "");
    let s2 = CREATOR_ROLE_BRACKET_SUFFIX_RE.replace(&s1, "");
    let s3 = CREATOR_ROLE_TRAILING_SUFFIX_RE.replace(&s2, "");
    s3.trim().to_owned()
}

fn collapse_cjk_adjacent_whitespace(text: &str) -> String {
    let trimmed = text.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    let chars: Vec<char> = trimmed.chars().collect();
    let mut out = String::with_capacity(trimmed.len());
    let mut idx = 0usize;
    while idx < chars.len() {
        let ch = chars[idx];
        if ch.is_whitespace() {
            let prev = out.chars().next_back();
            let mut next_idx = idx + 1;
            while next_idx < chars.len() && chars[next_idx].is_whitespace() {
                next_idx += 1;
            }
            let next = chars.get(next_idx).copied();
            if let (Some(p), Some(n)) = (prev, next)
                && !is_cjk_or_kana(p)
                && !is_cjk_or_kana(n)
            {
                out.push(' ');
            }
            idx = next_idx;
        } else {
            out.push(ch);
            idx += 1;
        }
    }
    out
}

fn is_cjk_or_kana(ch: char) -> bool {
    let code = ch as u32;
    (0x3040..=0x30FF).contains(&code)
        || (0x31F0..=0x31FF).contains(&code)
        || (0x3400..=0x4DBF).contains(&code)
        || (0x4E00..=0x9FFF).contains(&code)
        || (0xF900..=0xFAFF).contains(&code)
        || (0xFF66..=0xFF9F).contains(&code)
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum NaturalSortToken {
    Text(String),
    Number {
        whole_digits: String,
        fraction_digits: String,
    },
}

pub fn tokenize_natural_sort_key(input: &str) -> Vec<NaturalSortToken> {
    if input.is_empty() {
        return Vec::new();
    }
    let chars: Vec<char> = input.chars().collect();
    let mut tokens = Vec::with_capacity(8);
    let mut text_buf = String::new();
    let mut index = 0usize;

    while index < chars.len() {
        if let Some((tok, next_idx)) = try_read_numeric_token(&chars, index) {
            if !text_buf.is_empty() {
                tokens.push(NaturalSortToken::Text(std::mem::take(&mut text_buf)));
            }
            tokens.push(tok);
            index = next_idx;
        } else {
            text_buf.push(chars[index]);
            index += 1;
        }
    }
    if !text_buf.is_empty() {
        tokens.push(NaturalSortToken::Text(text_buf));
    }
    tokens
}

pub fn compare_natural_bookshelf_text(key_a: &str, key_b: &str) -> Ordering {
    let norm_a: String = key_a.nfkc().collect();
    let norm_b: String = key_b.nfkc().collect();
    let tokens_a = tokenize_natural_sort_key(&norm_a);
    let tokens_b = tokenize_natural_sort_key(&norm_b);
    compare_token_slices(&tokens_a, &tokens_b).then_with(|| {
        norm_a
            .to_lowercase()
            .cmp(&norm_b.to_lowercase())
            .then_with(|| norm_a.cmp(&norm_b))
    })
}

/// Batch-sorts a list of bookshelf keys in Rust using natural ordering and returns sorted original indices.
pub fn sort_bookshelf_indices(keys: &[String]) -> Vec<u32> {
    let prepared: Vec<(u32, String, Vec<NaturalSortToken>)> = keys
        .iter()
        .enumerate()
        .map(|(i, k)| {
            let norm: String = k.nfkc().collect();
            let tokens = tokenize_natural_sort_key(&norm);
            (i as u32, norm.to_lowercase(), tokens)
        })
        .collect();
    let mut order: Vec<usize> = (0..prepared.len()).collect();
    order.sort_by(|&a, &b| {
        compare_token_slices(&prepared[a].2, &prepared[b].2)
            .then_with(|| prepared[a].1.cmp(&prepared[b].1))
            .then_with(|| prepared[a].0.cmp(&prepared[b].0))
    });
    order.into_iter().map(|i| prepared[i].0).collect()
}

fn compare_token_slices(a: &[NaturalSortToken], b: &[NaturalSortToken]) -> Ordering {
    for (ta, tb) in a.iter().zip(b.iter()) {
        let ord = match (ta, tb) {
            (
                NaturalSortToken::Number {
                    whole_digits: wa,
                    fraction_digits: fa,
                },
                NaturalSortToken::Number {
                    whole_digits: wb,
                    fraction_digits: fb,
                },
            ) => wa
                .len()
                .cmp(&wb.len())
                .then_with(|| wa.cmp(wb))
                .then_with(|| fa.cmp(fb)),
            (NaturalSortToken::Number { .. }, NaturalSortToken::Text(_)) => Ordering::Less,
            (NaturalSortToken::Text(_), NaturalSortToken::Number { .. }) => Ordering::Greater,
            (NaturalSortToken::Text(sa), NaturalSortToken::Text(sb)) => {
                sa.to_lowercase().cmp(&sb.to_lowercase()).then_with(|| sa.cmp(sb))
            }
        };
        if ord != Ordering::Equal {
            return ord;
        }
    }
    a.len().cmp(&b.len())
}

fn try_read_numeric_token(chars: &[char], index: usize) -> Option<(NaturalSortToken, usize)> {
    let ch = chars[index];
    if ch.is_ascii_digit() {
        return Some(read_ascii_number_token(chars, index));
    }
    if is_chinese_numeral_char(ch) {
        return try_read_contextual_chinese_number(chars, index);
    }
    if order_position_rank(ch).is_some() {
        return try_read_contextual_order_word(chars, index);
    }
    if is_roman_digit_char(ch) {
        return try_read_contextual_roman_numeral(chars, index);
    }
    None
}

fn read_ascii_number_token(chars: &[char], start: usize) -> (NaturalSortToken, usize) {
    let mut end = start;
    while end < chars.len() && chars[end].is_ascii_digit() {
        end += 1;
    }
    let whole_raw: String = chars[start..end].iter().collect();
    let mut next_idx = end;
    let mut frac_raw = String::new();

    let preceded_by_dot = start >= 2 && chars[start - 1] == '.' && chars[start - 2].is_ascii_digit();
    if !preceded_by_dot && has_dot_digits_at(chars, end) {
        let mut frac_end = end + 1;
        while frac_end < chars.len() && chars[frac_end].is_ascii_digit() {
            frac_end += 1;
        }
        if !has_dot_digits_at(chars, frac_end) {
            frac_raw = chars[end + 1..frac_end].iter().collect();
            next_idx = frac_end;
        }
    }
    let whole = whole_raw.trim_start_matches('0');
    let whole_digits = if whole.is_empty() {
        "0".to_owned()
    } else {
        whole.to_owned()
    };
    let fraction_digits = frac_raw.trim_end_matches('0').to_owned();
    (
        NaturalSortToken::Number {
            whole_digits,
            fraction_digits,
        },
        next_idx,
    )
}

fn try_read_contextual_chinese_number(
    chars: &[char],
    start: usize,
) -> Option<(NaturalSortToken, usize)> {
    let mut end = start;
    while end < chars.len() && is_chinese_numeral_char(chars[end]) {
        end += 1;
    }
    if !has_chinese_ordinal_context(chars, start, end) {
        return None;
    }
    let value = parse_chinese_number(&chars[start..end])?;
    Some((
        NaturalSortToken::Number {
            whole_digits: value.to_string(),
            fraction_digits: String::new(),
        },
        end,
    ))
}

fn has_chinese_ordinal_context(chars: &[char], start: usize, end: usize) -> bool {
    let prev_ns = find_prev_non_space(chars, start);
    let prev_char = prev_ns.map(|i| chars[i]);
    let next_ns = find_next_non_space(chars, end);
    let next_char = next_ns.map(|i| chars[i]);

    if prev_char == Some('第') && prev_ns.is_some_and(|i| start - i <= 2) {
        return true;
    }
    if start > 0 && end < chars.len() && is_matching_bracket_pair(chars[start - 1], chars[end]) {
        return true;
    }
    if let (Some(pc), Some(pi)) = (prev_char, prev_ns)
        && VOLUME_PREFIX_QUANTIFIERS.contains(pc)
        && start - pi <= 2
        && (end == chars.len() || is_right_boundary(chars[end]))
    {
        return true;
    }
    if let (Some(nc), Some(ni)) = (next_char, next_ns)
        && VOLUME_SUFFIX_QUANTIFIERS.contains(nc)
        && ni - end <= 1
    {
        let before_ok = start == 0 || is_left_boundary(chars[start - 1]);
        let after_ok = ni + 1 == chars.len() || is_right_boundary(chars[ni + 1]);
        if before_ok && after_ok {
            return true;
        }
    }
    false
}

fn try_read_contextual_order_word(
    chars: &[char],
    start: usize,
) -> Option<(NaturalSortToken, usize)> {
    let rank = order_position_rank(chars[start])?;
    let end = start + 1;
    if start > 0 && end < chars.len() && is_matching_bracket_pair(chars[start - 1], chars[end]) {
        return Some((
            NaturalSortToken::Number {
                whole_digits: rank.to_string(),
                fraction_digits: String::new(),
            },
            end,
        ));
    }
    let before_ok = start == 0 || is_left_boundary(chars[start - 1]);
    if before_ok
        && let Some(&nc) = chars.get(end)
        && ORDER_WORD_QUANTIFIERS.contains(nc)
        && (end + 1 == chars.len() || is_right_boundary(chars[end + 1]))
    {
        return Some((
            NaturalSortToken::Number {
                whole_digits: rank.to_string(),
                fraction_digits: String::new(),
            },
            end,
        ));
    }
    None
}

fn try_read_contextual_roman_numeral(
    chars: &[char],
    start: usize,
) -> Option<(NaturalSortToken, usize)> {
    if start == 0 || chars[start - 1].is_ascii_alphanumeric() {
        return None;
    }
    let mut end = start;
    while end < chars.len() && is_roman_digit_char(chars[end]) {
        end += 1;
    }
    if end < chars.len() && chars[end].is_ascii_alphanumeric() {
        return None;
    }
    let value = parse_roman_numeral(&chars[start..end])?;
    if end - start == 1 && !has_strict_single_roman_context(chars, start, end) {
        return None;
    }
    Some((
        NaturalSortToken::Number {
            whole_digits: value.to_string(),
            fraction_digits: String::new(),
        },
        end,
    ))
}

fn has_strict_single_roman_context(chars: &[char], start: usize, end: usize) -> bool {
    if end == chars.len() {
        return true;
    }
    if start > 0 && is_matching_bracket_pair(chars[start - 1], chars[end]) {
        return true;
    }
    if ROMAN_FOLLOW_DELIMITERS.contains(chars[end]) {
        return true;
    }
    let mut cursor = start as isize - 1;
    while cursor >= 0 && is_roman_keyword_separator(chars[cursor as usize]) {
        cursor -= 1;
    }
    if cursor < 0 {
        return false;
    }
    let word_end = (cursor + 1) as usize;
    while cursor >= 0 && chars[cursor as usize].is_ascii_alphabetic() {
        cursor -= 1;
    }
    let word_start = (cursor + 1) as usize;
    let word: String = chars[word_start..word_end]
        .iter()
        .map(|c| c.to_ascii_lowercase())
        .collect();
    ROMAN_PREFIX_KEYWORDS.contains(&word.as_str())
}

fn parse_chinese_number(raw: &[char]) -> Option<u64> {
    if raw.is_empty() {
        return None;
    }
    if raw.iter().all(|&c| chinese_unit_value(c).is_none()) {
        let mut acc = 0u64;
        for &c in raw {
            let d = chinese_digit_value(c)?;
            acc = acc.checked_mul(SMALL_DIGIT_UNIT_TEN)?.checked_add(d)?;
        }
        return Some(acc);
    }
    let mut total = 0u64;
    let mut section = 0u64;
    let mut current_digit: Option<u64> = None;
    let mut last_unit = u64::MAX;
    let mut saw_zero = false;
    for &c in raw {
        if let Some(d) = chinese_digit_value(c) {
            if d == 0 {
                if current_digit.is_some() || saw_zero {
                    return None;
                }
                saw_zero = true;
            } else {
                if current_digit.is_some() {
                    return None;
                }
                current_digit = Some(d);
                saw_zero = false;
            }
        } else if let Some(unit) = chinese_unit_value(c) {
            if unit == LARGE_UNIT_TEN_THOUSAND {
                if saw_zero {
                    return None;
                }
                if let Some(d) = current_digit.take() {
                    section += d;
                }
                total += section.max(1) * LARGE_UNIT_TEN_THOUSAND;
                section = 0;
                last_unit = u64::MAX;
            } else {
                if unit >= last_unit {
                    return None;
                }
                let mult = match current_digit.take() {
                    Some(d) => d,
                    None if unit == SMALL_DIGIT_UNIT_TEN && (section == 0 || saw_zero) => 1,
                    None => return None,
                };
                section += mult * unit;
                last_unit = unit;
                saw_zero = false;
            }
        } else {
            return None;
        }
    }
    if saw_zero {
        return None;
    }
    Some(total + section + current_digit.unwrap_or(0))
}

fn parse_roman_numeral(raw: &[char]) -> Option<u32> {
    if raw.is_empty() {
        return None;
    }
    let mut total = 0u32;
    let mut idx = 0usize;
    while idx < raw.len() {
        let curr = roman_digit_value(raw[idx])?;
        let next = raw.get(idx + 1).and_then(|&c| roman_digit_value(c));
        if let Some(n) = next
            && curr < n
        {
            total += n - curr;
            idx += 2;
        } else {
            total += curr;
            idx += 1;
        }
    }
    if !(1..=MAX_ROMAN_NUMERAL_VALUE).contains(&total) {
        return None;
    }
    let canonical = to_canonical_roman(total);
    let raw_str: String = raw.iter().collect();
    (canonical == raw_str).then_some(total)
}

fn to_canonical_roman(mut val: u32) -> String {
    let mut out = String::new();
    while val >= 10 {
        out.push('X');
        val -= 10;
    }
    match val {
        9 => out.push_str("IX"),
        5..=8 => {
            out.push('V');
            for _ in 0..(val - 5) {
                out.push('I');
            }
        }
        4 => out.push_str("IV"),
        _ => {
            for _ in 0..val {
                out.push('I');
            }
        }
    }
    out
}

fn roman_digit_value(ch: char) -> Option<u32> {
    match ch {
        'I' => Some(1),
        'V' => Some(5),
        'X' => Some(10),
        _ => None,
    }
}

fn is_chinese_numeral_char(ch: char) -> bool {
    chinese_digit_value(ch).is_some() || chinese_unit_value(ch).is_some()
}

fn chinese_digit_value(ch: char) -> Option<u64> {
    match ch {
        '零' | '〇' => Some(0),
        '一' => Some(1),
        '二' | '两' | '兩' => Some(2),
        '三' => Some(3),
        '四' => Some(4),
        '五' => Some(5),
        '六' => Some(6),
        '七' => Some(7),
        '八' => Some(8),
        '九' => Some(9),
        _ => None,
    }
}

fn chinese_unit_value(ch: char) -> Option<u64> {
    match ch {
        '十' => Some(SMALL_DIGIT_UNIT_TEN),
        '百' => Some(SMALL_DIGIT_UNIT_HUNDRED),
        '千' => Some(SMALL_DIGIT_UNIT_THOUSAND),
        '万' | '萬' => Some(LARGE_UNIT_TEN_THOUSAND),
        _ => None,
    }
}

fn order_position_rank(ch: char) -> Option<u32> {
    match ch {
        '上' | '前' => Some(1),
        '中' => Some(2),
        '下' | '后' | '後' => Some(3),
        _ => None,
    }
}

fn is_matching_bracket_pair(open: char, close: char) -> bool {
    OPENING_BRACKETS
        .iter()
        .position(|&c| c == open)
        .is_some_and(|i| CLOSING_BRACKETS.get(i) == Some(&close))
}

fn is_left_boundary(ch: char) -> bool {
    SEPARATOR_CHARS.contains(ch) || OPENING_BRACKETS.contains(&ch)
}

fn is_right_boundary(ch: char) -> bool {
    SEPARATOR_CHARS.contains(ch) || CLOSING_BRACKETS.contains(&ch)
}

fn has_dot_digits_at(chars: &[char], idx: usize) -> bool {
    idx + 1 < chars.len() && chars[idx] == '.' && chars[idx + 1].is_ascii_digit()
}

fn is_roman_digit_char(ch: char) -> bool {
    matches!(ch, 'I' | 'V' | 'X')
}

fn is_roman_keyword_separator(ch: char) -> bool {
    ch.is_whitespace() || matches!(ch, '.' | '-' | '_')
}

fn find_prev_non_space(chars: &[char], before: usize) -> Option<usize> {
    let mut cur = before as isize - 1;
    while cur >= 0 && chars[cur as usize].is_whitespace() {
        cur -= 1;
    }
    (cur >= 0).then_some(cur as usize)
}

fn find_next_non_space(chars: &[char], from: usize) -> Option<usize> {
    let mut cur = from;
    while cur < chars.len() && chars[cur].is_whitespace() {
        cur += 1;
    }
    (cur < chars.len()).then_some(cur)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cjk_fold_and_group_key_normalize_variants() {
        assert_eq!(fold_cjk_variants("宮崎駿與黒澤明"), "宫崎骏与黑泽明");
        assert_eq!(
            normalize_bookshelf_group_key("作者：東野 圭吾（著）", true, true),
            "东野圭吾"
        );
    }

    #[test]
    fn natural_sort_orders_arabic_chinese_roman_and_order_words() {
        let keys = vec![
            "三体 第十卷".to_owned(),
            "三体 第二卷".to_owned(),
            "三体 第一卷".to_owned(),
            "Dune Vol.10".to_owned(),
            "Dune Vol.2".to_owned(),
            "Dune Vol.1.5".to_owned(),
            "作品（下）".to_owned(),
            "作品（上）".to_owned(),
        ];
        let sorted_idx = sort_bookshelf_indices(&keys);
        let sorted: Vec<&str> = sorted_idx.iter().map(|&i| keys[i as usize].as_str()).collect();
        assert_eq!(
            sorted,
            vec![
                "Dune Vol.1.5",
                "Dune Vol.2",
                "Dune Vol.10",
                "三体 第一卷",
                "三体 第二卷",
                "三体 第十卷",
                "作品（上）",
                "作品（下）",
            ]
        );
    }
}
