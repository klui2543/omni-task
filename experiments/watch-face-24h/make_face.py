"""Writes face/res/raw/watchface.xml. The dial is regular, so its ticks and slots are computed, not typed."""
import math
import pathlib

C = 225
APP = "app.omnitask.facetest"
out = []
w = out.append


def text(x, y, width, height, size, body, color, name, weight="NORMAL", variant="", alpha=255, ellipsis=False):
    return (
        f'<PartText x="{x}" y="{y}" width="{width}" height="{height}" name="{name}" alpha="{alpha}">{variant}'
        f'<Text align="CENTER" ellipsis="{str(ellipsis).upper()}">'
        f'<Font family="SYNC_TO_DEVICE" size="{size}" weight="{weight}" color="{color}">{body}</Font></Text></PartText>'
    )


def in_standby(alpha):
    return f'<Variant mode="AMBIENT" target="alpha" value="{alpha}" />'


def slot(number, name, box, kind, service, inner, bound):
    x, y, width, height = box
    w(f'''    <ComplicationSlot slotId="{number}" name="{name}" displayName="{name}" x="{x}" y="{y}" width="{width}" height="{height}" supportedTypes="{kind} EMPTY" isCustomizable="TRUE">
      <DefaultProviderPolicy primaryProvider="{APP}/{APP}.{service}" primaryProviderType="{kind}" defaultSystemProvider="EMPTY" defaultSystemProviderType="EMPTY" />
      {bound}
      <Complication type="{kind}">
        {inner}
      </Complication>
    </ComplicationSlot>''')


def oval(size):
    return f'<BoundingOval x="0" y="0" width="{size}" height="{size}" />'


w('''<?xml version="1.0" encoding="utf-8"?>
<!-- Written by make_face.py. Rings from the outside in: A photo image, B small image, C drawn by the watch. -->
<WatchFace width="450" height="450" clipShape="CIRCLE">
  <Metadata key="CLOCK_TYPE" value="DIGITAL" />
  <Metadata key="PREVIEW_TIME" value="14:20:00" />
  <Scene backgroundColor="#FF000000">''')

slot(1, "ring_a", (0, 0, 450, 450), "PHOTO_IMAGE", "PhotoRing",
     '<PartImage x="0" y="0" width="450" height="450"><Image resource="[COMPLICATION.PHOTO_IMAGE]" /></PartImage>',
     oval(450))
slot(2, "ring_b", (45, 45, 360, 360), "SMALL_IMAGE", "SmallRing",
     f'<PartImage x="0" y="0" width="360" height="360">{in_standby(0)}<Image resource="[COMPLICATION.SMALL_IMAGE]" /></PartImage>\n        '
     f'<PartImage x="0" y="0" width="360" height="360" alpha="0">{in_standby(255)}<Image resource="[COMPLICATION.SMALL_IMAGE_AMBIENT]" /></PartImage>',
     oval(360))
for number, name, service, start, end in ((3, "ring_c1", "MorningRing", 0, 180), (4, "ring_c2", "EveningRing", 180, 360)):
    arc = f'centerX="143" centerY="143" width="260" height="260" startAngle="{start}" endAngle="{end}"'
    slot(number, name, (82, 82, 286, 286), "WEIGHTED_ELEMENTS", service,
         f'<PartDraw x="0" y="0" width="286" height="286"><Arc {arc}><WeightedStroke colors="[COMPLICATION.WEIGHTED_ELEMENTS_COLORS]" '
         'weights="[COMPLICATION.WEIGHTED_ELEMENTS_WEIGHTS]" thickness="12" cap="BUTT" /></Arc></PartDraw>',
         f'<BoundingArc {arc} thickness="24" />')

# Hour ticks and numbers, on the dark band between A and B.
w('    <PartDraw x="0" y="0" width="450" height="450" name="ticks">')
for hour in (h for h in range(24) if h % 6):
    a = math.radians(hour * 15)
    s, c = math.sin(a), -math.cos(a)
    near, far, thick = (185, 193, 2) if hour % 3 else (183, 195, 3)
    w(f'      <Line startX="{C + near * s:.1f}" startY="{C + near * c:.1f}" endX="{C + far * s:.1f}" endY="{C + far * c:.1f}"><Stroke color="#FF9A9A9A" thickness="{thick}" /></Line>')
w('    </PartDraw>')
for hour in (0, 6, 12, 18):
    a = math.radians(hour * 15)
    w("    " + text(round(C + 189 * math.sin(a)) - 20, round(C - 189 * math.cos(a)) - 12, 40, 24, 18, hour or 24, "#FFD0D0D0", f"hour_{hour}", "BOLD"))
# 21:00 is free of sample events, and the system draws its own icons at the bottom, so the letters sit there.
for letter, radius in (("A", 211), ("B", 166), ("C", 130)):
    offset = radius * math.sqrt(0.5)
    w("    " + text(round(C - offset) - 15, round(C - offset) - 12, 30, 24, 18, letter, "#FFFFFFFF", f"label_{letter}", "BOLD"))

# The hand goes round once a day, midnight at the top.
w('''    <Group x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" name="now">
      <Transform target="angle" value="([HOUR_0_23] * 60 + [MINUTE]) * 0.25" />
      <PartDraw x="0" y="0" width="450" height="450">
        <Line startX="225" startY="2" endX="225" endY="110"><Stroke color="#FF000000" thickness="9" /></Line>
        <Line startX="225" startY="2" endX="225" endY="110"><Stroke color="#FFFFFFFF" thickness="3" /></Line>
      </PartDraw>
    </Group>
    <DigitalClock x="135" y="138" width="180" height="58">
      <TimeText x="0" y="0" width="180" height="58" format="hh:mm" hourFormat="24" align="CENTER">
        <Font family="SYNC_TO_DEVICE" size="50" weight="NORMAL" color="#FFFFFFFF" />
      </TimeText>
    </DigitalClock>''')


def field(key):
    return f'<Template>%s<Parameter expression="[COMPLICATION.{key}]" /></Template>'


slot(5, "event", (125, 198, 200, 74), "LONG_TEXT", "EventText",
     text(0, 0, 200, 38, 27, field("TITLE"), "#FFFFFFFF", "title", "BOLD", ellipsis=True) + "\n        "
     + text(0, 38, 200, 34, 23, field("TEXT"), "#FFE0E0E0", "left", ellipsis=True),
     '<BoundingBox x="0" y="0" width="200" height="74" />')
# Says which of the two screens a photo of the watch shows.
w("    " + text(165, 276, 120, 28, 18, "ปกติ", "#FFB0B0B0", "mode_active", variant=in_standby(0)))
w("    " + text(165, 276, 120, 28, 18, "Standby", "#FFFFFFFF", "mode_standby", variant=in_standby(255), alpha=0))
w("  </Scene>\n</WatchFace>")

pathlib.Path(__file__).with_name("face").joinpath("res/raw/watchface.xml").write_text("\n".join(out) + "\n", encoding="utf-8")
