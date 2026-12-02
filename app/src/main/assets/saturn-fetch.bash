# saturn-fetch: system info with a little Saturn (installed by the app; @VERSION@/@PI@ filled in then).
# Usage: saturn-fetch  (also answers to neofetch / fastfetch when those aren't installed)
art=(
  $' \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m\e[38;2;245;181;92m▄\e[0m\e[38;2;255;191;97m▄\e[0m\e[38;2;234;173;88;48;2;255;190;96m▀\e[0m\e[38;2;228;169;86;48;2;249;184;93m▀\e[0m\e[38;2;215;159;80;48;2;237;175;89m▀\e[0m\e[38;2;196;145;74;48;2;221;163;83m▀\e[0m\e[38;2;173;128;65;48;2;200;148;75m▀\e[0m\e[38;2;144;106;54;48;2;174;129;65m▀\e[0m\e[38;2;142;105;53m▄\e[0m\e[38;2;96;71;36m▄\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▄\e[0m \e[0m'
  $' \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m\e[38;2;167;109;51;48;2;202;149;76m▀\e[0m\e[38;2;182;119;56;48;2;182;119;56m▀\e[0m\e[38;2;184;120;56;48;2;179;117;55m▀\e[0m\e[38;2;182;119;56;48;2;172;112;53m▀\e[0m\e[38;2;176;115;54;48;2;162;106;50m▀\e[0m\e[38;2;190;141;71;48;2;151;98;46m▀\e[0m\e[38;2;178;132;67;48;2;138;90;42m▀\e[0m\e[38;2;163;120;61;48;2;123;80;37m▀\e[0m\e[38;2;144;106;54;48;2;106;69;32m▀\e[0m\e[38;2;121;89;45;48;2;86;56;26m▀\e[0m\e[38;2;91;67;34;48;2;64;42;19m▀\e[0m\e[38;2;53;39;20;48;2;40;26;12m▀\e[0m \e[0m\e[38;2;236;214;168m▀\e[0m\e[38;2;236;214;168;48;2;236;214;168m▀\e[0m \e[0m\e[38;2;196;160;110;48;2;196;160;110m▀\e[0m\e[38;2;196;160;110;48;2;196;160;110m▀\e[0m'
  $' \e[0m \e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110;48;2;236;214;168m▀\e[0m\e[38;2;236;214;168m▀\e[0m\e[38;2;228;169;85;48;2;186;138;70m▀\e[0m\e[38;2;233;172;87;48;2;194;143;73m▀\e[0m\e[38;2;229;169;86;48;2;194;143;72m▀\e[0m\e[38;2;220;163;82;48;2;189;139;71m▀\e[0m\e[38;2;207;153;78;48;2;180;133;67m▀\e[0m\e[38;2;192;142;72;48;2;168;124;63m▀\e[0m\e[38;2;173;128;65;48;2;152;112;57m▀\e[0m\e[38;2;152;112;57;48;2;134;99;50m▀\e[0m\e[38;2;128;95;48;48;2;112;82;42m▀\e[0m\e[38;2;102;75;38;48;2;85;63;32m▀\e[0m\e[38;2;71;52;26;48;2;59;44;22m▀\e[0m\e[38;2;54;40;20;48;2;236;214;168m▀\e[0m\e[38;2;236;214;168m▄\e[0m\e[38;2;236;214;168;48;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▄\e[0m\e[38;2;196;160;110m▀\e[0m \e[0m \e[0m'
  $'\e[38;2;196;160;110;48;2;196;160;110m▀\e[0m\e[38;2;196;160;110;48;2;196;160;110m▀\e[0m \e[0m\e[38;2;236;214;168;48;2;236;214;168m▀\e[0m\e[38;2;236;214;168m▄\e[0m \e[0m\e[38;2;117;76;36;48;2;111;82;42m▀\e[0m\e[38;2;123;80;38;48;2;127;94;47m▀\e[0m\e[38;2;122;80;37;48;2;126;93;47m▀\e[0m\e[38;2;118;77;36;48;2;119;88;45m▀\e[0m\e[38;2;111;72;34;48;2;236;214;168m▀\e[0m\e[38;2;102;66;31;48;2;236;214;168m▀\e[0m\e[38;2;90;59;27;48;2;236;214;168m▀\e[0m\e[38;2;77;50;23;48;2;196;160;110m▀\e[0m\e[38;2;61;40;18;48;2;196;160;110m▀\e[0m\e[38;2;236;214;168;48;2;42;27;13m▀\e[0m\e[38;2;43;28;13;48;2;42;27;12m▀\e[0m\e[38;2;196;160;110;48;2;41;27;12m▀\e[0m \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m'
  $' \e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110m▀\e[0m\e[38;2;196;160;110;48;2;53;39;19m▀\e[0m\e[38;2;196;160;110;48;2;53;39;20m▀\e[0m\e[38;2;76;56;28;48;2;54;40;20m▀\e[0m\e[38;2;59;44;22;48;2;55;40;20m▀\e[0m\e[38;2;59;44;22;48;2;55;41;20m▀\e[0m\e[38;2;59;43;22;48;2;56;41;21m▀\e[0m\e[38;2;58;43;22m▀\e[0m\e[38;2;58;43;21m▀\e[0m \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m \e[0m'
)
artw=24
A=$'\e[38;2;242;179;91m'; C=$'\e[38;2;111;183;204m'; D=$'\e[2m'; B=$'\e[1m'; R=$'\e[0m'

cols=${COLUMNS:-0}
[ "$cols" -gt 0 ] 2>/dev/null || cols=$(stty size 2>/dev/null | cut -d' ' -f2)
[ "$cols" -gt 0 ] 2>/dev/null || cols=60

prop() { getprop "$1" 2>/dev/null; }
gb() { awk -v k="$1" 'BEGIN{printf "%.1f", k/1048576}'; }

maker=$(prop ro.product.manufacturer); model=$(prop ro.product.model)
name=$(prop ro.product.marketname); [ -n "$name" ] || name="$maker $model"
android=$(prop ro.build.version.release); sdk=$(prop ro.build.version.sdk)
soc=$(prop ro.soc.model); [ -n "$soc" ] || soc=$(prop ro.board.platform)
cores=$(grep -c '^processor' /proc/cpuinfo 2>/dev/null)
kernel=$(uname -r 2>/dev/null); kernel=${kernel%%-*}

up=$(cut -d. -f1 /proc/uptime 2>/dev/null); up=${up:-0}
d=$((up/86400)); h=$((up%86400/3600)); m=$((up%3600/60))
if [ $d -gt 0 ]; then uptime="${d}d ${h}h"; elif [ $h -gt 0 ]; then uptime="${h}h ${m}m"; else uptime="${m}m"; fi

total=$(awk '/^MemTotal/{print $2}' /proc/meminfo 2>/dev/null); avail=$(awk '/^MemAvailable/{print $2}' /proc/meminfo 2>/dev/null)
mem="$(gb $((total-avail))) / $(gb $total) GB"
set -- $(df -k "$HOME" 2>/dev/null | tail -1); dsize=$2; dused=$3
disk="$(gb ${dused:-0}) / $(gb ${dsize:-0}) GB"

# node's version, asked once per install (starting node takes a moment on a phone).
nv_cache="${BASH_SOURCE[0]%/*}/.saturn-node-version"
nodev=$(cat "$nv_cache" 2>/dev/null)
[ -n "$nodev" ] || { nodev=$(node -v 2>/dev/null); nodev=${nodev#v}; [ -n "$nodev" ] && echo "$nodev" > "$nv_cache" 2>/dev/null; }
set_file="$HOME/.pi/agent/settings.json"
prov=$(sed -n 's/.*"defaultProvider"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$set_file" 2>/dev/null | head -1)
mdl=$(sed -n 's/.*"defaultModel"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$set_file" 2>/dev/null | head -1)
model_line="${mdl:-not set}"; [ -n "$prov" ] && model_line="$prov/$model_line"
npmn=$(ls "$PREFIX/lib/node_modules" 2>/dev/null | grep -vc '^npm$')
linux=off; [ -d "$PREFIX/../linux/alpine/etc" ] && linux="alpine"

info=(
  "${A}${B}saturn${R}${D}@${R}${C}${B}${model:-phone}${R}"
  "${D}──────────────────────${R}"
  "os|Android $android (API $sdk)"
  "device|$name"
  "chip|$soc · $cores cores"
  "kernel|$kernel"
  "memory|$mem"
  "storage|$disk"
  "app|Saturn @VERSION@ · pi @PI@"
  "model|$model_line"
  "runtime|node $nodev · bash ${BASH_VERSION%%(*}"
  "extras|$npmn npm tools · linux $linux"
  ""
  "colors"
)

[ "$up" -gt 0 ] && info=("${info[@]:0:6}" "uptime|$uptime" "${info[@]:6}")
side=1; [ "$cols" -lt $((artw + 44)) ] && side=0
room=$(( side ? cols - artw - 4 : cols - 2 ))

line() { # $1 = one info entry
  local e="$1"
  case "$e" in
    "") return ;;
    colors) local s="" c; for c in 0 1 2 3 4 5 6 7; do s+=$'\e[4'$c'm   '; done; printf '%s%s' "$s" "$R"; return ;;
    *"|"*) local k="${e%%|*}" v="${e#*|}" max=$((room - 9))
           [ ${#v} -gt $max ] && [ $max -gt 3 ] && v="${v:0:$((max-1))}…"
           printf '%s%-8s%s %s' "$A" "$k" "$R" "$v" ;;
    *) printf '%s' "$e" ;;
  esac
}

echo
if [ $side -eq 1 ]; then
  n=${#info[@]}; [ ${#art[@]} -gt $n ] && n=${#art[@]}
  off=$(( (n - ${#art[@]}) / 2 ))
  for ((i=0; i<n; i++)); do
    j=$((i - off)); a=""
    if [ $j -ge 0 ] && [ $j -lt ${#art[@]} ]; then a="${art[$j]}"; else a=$(printf '%*s' $artw ''); fi
    printf ' %s  %s\n' "$a" "$(line "${info[$i]}")"
  done
else
  pad=$(( (cols - artw) / 2 )); [ $pad -gt 12 ] && pad=12; [ $pad -lt 1 ] && pad=1
  for a in "${art[@]}"; do printf '%*s%s\n' $pad '' "$a"; done
  echo
  for e in "${info[@]}"; do printf ' %s\n' "$(line "$e")"; done
fi
echo
