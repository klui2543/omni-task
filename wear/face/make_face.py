"""Writes res/raw/watchface.xml: the dial's picture (Dial.kt) twice, then the hands and the clock, which the watch draws itself."""
import pathlib

APP = "app.omnitask"
CODE = "app.omnitask.wear.face"
RED = "#FFFF1F4B"
out = []
w = out.append


def slot(number, name, kind, service, picture):
    w(f'''    <ComplicationSlot slotId="{number}" name="{name}" displayName="{name}" x="0" y="0" width="450" height="450" supportedTypes="{kind} EMPTY" isCustomizable="TRUE">
      <DefaultProviderPolicy primaryProvider="{APP}/{CODE}.{service}" primaryProviderType="{kind}" defaultSystemProvider="EMPTY" defaultSystemProviderType="EMPTY" />
      <BoundingOval x="0" y="0" width="450" height="450" />
      <Complication type="{kind}">
        {picture}
      </Complication>
    </ComplicationSlot>''')


def image(source, active, standby):
    return (
        f'<PartImage x="0" y="0" width="450" height="450" alpha="{active}"><Variant mode="AMBIENT" target="alpha" value="{standby}" />'
        f'<Image resource="[COMPLICATION.{source}]" /></PartImage>'
    )


def line(top, bottom, color, thickness, more=""):
    return f'        <Line startX="225" startY="{225 - top}" endX="225" endY="{225 - bottom}"><Stroke color="{color}" thickness="{thickness}"{more} /></Line>'


def hand(name, angle, *parts):
    w(f'''    <Group x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" name="{name}">
      <Transform target="angle" value="{angle}" />''')
    if name == "second":
        w('      <Variant mode="AMBIENT" target="alpha" value="0" />')
    w('      <PartDraw x="0" y="0" width="450" height="450">')
    out.extend(parts)
    w("      </PartDraw>\n    </Group>")


w('''<?xml version="1.0" encoding="utf-8"?>
<!-- Written by make_face.py. The small picture lies under the big one: whichever the watch keeps in Standby shows. -->
<WatchFace width="450" height="450" clipShape="CIRCLE">
  <Metadata key="CLOCK_TYPE" value="DIGITAL" />
  <Metadata key="PREVIEW_TIME" value="10:25:00" />
  <Scene backgroundColor="#FF000000">''')
# Only seen while no picture has arrived: the picture has its own ring.
w('''    <PartDraw x="0" y="0" width="450" height="450" name="bare_ring">
      <Ellipse x="165" y="165" width="120" height="120"><Stroke color="#FFFFFFFF" thickness="8.5" /></Ellipse>
    </PartDraw>''')
slot(1, "small_picture", "SMALL_IMAGE", "SmallPicture", image("SMALL_IMAGE", 255, 0) + "\n        " + image("SMALL_IMAGE_AMBIENT", 0, 255))
slot(2, "big_picture", "PHOTO_IMAGE", "BigPicture", image("PHOTO_IMAGE", 255, 255))

# The hands start outside the hub (radius 74.5), which is in the picture. On a day with all-day events the picture is
# drawn at .957 to make room for their tabs, which a face cannot know, so the lengths here fit both. Round ends reach half a width further.
ROUND = ' cap="ROUND"'
hand("minute", "[MINUTE] * 6", line(100, 72, RED, 5), line(177.5, 90, RED, 5, ROUND))
# The hour hand goes round twice a day.
hand("hour", "(([HOUR_0_23] % 12) * 60 + [MINUTE]) * 0.5",
     line(203, 144, "#66FF1F4B", 10, ' dashIntervals="3.5 3.5" dashPhase="0"'),
     line(100, 72, RED, 10.5), line(137.75, 90, RED, 10.5, ROUND))
hand("second", "[SECOND] * 6", line(197.5, 176.5, RED, 5, ROUND))
w('''    <DigitalClock x="170" y="201" width="110" height="34">
      <TimeText x="0" y="0" width="110" height="34" format="hh:mm" hourFormat="24" align="CENTER">
        <Font family="SYNC_TO_DEVICE" size="28" weight="BOLD" color="#FFFFFFFF" />
      </TimeText>
    </DigitalClock>
    <PartText x="175" y="229" width="100" height="26" name="date">
      <Text align="CENTER"><Font family="SYNC_TO_DEVICE" size="21" weight="MEDIUM" color="#FFFFFFFF"><Template>%s %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /></Template></Font></Text>
    </PartText>
  </Scene>
</WatchFace>''')

pathlib.Path(__file__).with_name("res").joinpath("raw/watchface.xml").write_text("\n".join(out) + "\n", encoding="utf-8")
