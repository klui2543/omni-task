"""Writes face/res/raw/watchface.xml: the dial's picture twice, then the hand and the clock, which the watch draws itself."""
import pathlib

APP = "app.omnitask.facetest"
out = []
w = out.append


def slot(number, name, kind, service, picture):
    w(f'''    <ComplicationSlot slotId="{number}" name="{name}" displayName="{name}" x="0" y="0" width="450" height="450" supportedTypes="{kind} EMPTY" isCustomizable="TRUE">
      <DefaultProviderPolicy primaryProvider="{APP}/{APP}.{service}" primaryProviderType="{kind}" defaultSystemProvider="EMPTY" defaultSystemProviderType="EMPTY" />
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


w('''<?xml version="1.0" encoding="utf-8"?>
<!-- Written by make_face.py. The small picture lies under the big one: whichever the watch keeps in Standby shows. -->
<WatchFace width="450" height="450" clipShape="CIRCLE">
  <Metadata key="CLOCK_TYPE" value="DIGITAL" />
  <Metadata key="PREVIEW_TIME" value="14:20:00" />
  <Scene backgroundColor="#FF000000">''')

# Only seen while no picture has arrived: the picture has its own ring, coloured by the running event.
w('''    <PartDraw x="0" y="0" width="450" height="450" name="bare_ring">
      <Ellipse x="168" y="168" width="114" height="114"><Stroke color="#FFFFFFFF" thickness="6" /></Ellipse>
    </PartDraw>''')

# Not the numbers an earlier test used (1 to 5): the watch may remember what those slots showed.
slot(6, "small_picture", "SMALL_IMAGE", "SmallPicture", image("SMALL_IMAGE", 255, 0) + "\n        " + image("SMALL_IMAGE_AMBIENT", 0, 255))
slot(7, "big_picture", "PHOTO_IMAGE", "BigPicture", image("PHOTO_IMAGE", 255, 255))


def line(top, bottom, color, thickness, dash=""):
    return f'<Line startX="225" startY="{225 - top}" endX="225" endY="{225 - bottom}"><Stroke color="{color}" thickness="{thickness}"{dash} /></Line>'


# Nothing here covers the ring from 53 to 66: that one is in the dial's picture (Dial.kt), hands start outside it.
# The hand goes round twice a day, like an hour hand.
hand = [
    line(150, 66, "#FF000000", 13), line(216, 150, "#FF000000", 8),
    line(150, 66, "#FFFF2348", 7), line(212, 153, "#FFFF2348", 4, ' dashIntervals="8 6" dashPhase="0"'),
]
# The minute hand: thin and dotted, all the way to the rim, under the hour hand.
w('''    <Group x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" name="minute">
      <Transform target="angle" value="[MINUTE] * 6" />
      <PartDraw x="0" y="0" width="450" height="450">''')
w("        " + line(221, 66, "#BF000000", 8))
w("        " + line(221, 66, "#FFFF2348", 4.5, ' dashIntervals="6 5" dashPhase="0"'))
w('''      </PartDraw>
    </Group>''')
w('''    <Group x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" name="now">
      <Transform target="angle" value="(([HOUR_0_23] % 12) * 60 + [MINUTE]) * 0.5" />
      <PartDraw x="0" y="0" width="450" height="450">''')
for part in hand:
    w("        " + part)
w('''        <Ellipse x="213.5" y="-0.5" width="23" height="23"><Fill color="#FF000000" /></Ellipse>
        <Ellipse x="216.5" y="2.5" width="17" height="17"><Fill color="#FFFF2348" /></Ellipse>
      </PartDraw>
    </Group>
''' + f'''    <Group x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" name="second">
      <Variant mode="AMBIENT" target="alpha" value="0" />
      <Transform target="angle" value="[SECOND] * 6" />
      <PartDraw x="0" y="0" width="450" height="450">
        {line(225, 186, "#FF000000", 10)}
        {line(225, 188, "#FFFF2348", 6)}
      </PartDraw>
    </Group>
    <PartDraw x="0" y="0" width="450" height="450" name="hub">
      <Ellipse x="172" y="172" width="106" height="106"><Fill color="#FF17181A" /></Ellipse>
    </PartDraw>
    <DigitalClock x="170" y="194" width="110" height="44">
      <TimeText x="0" y="0" width="110" height="44" format="hh:mm" hourFormat="24" align="CENTER">
        <Font family="SYNC_TO_DEVICE" size="35" weight="BOLD" color="#FFFFFFFF" />
      </TimeText>
    </DigitalClock>
    <PartText x="175" y="234" width="100" height="28" name="date">
      <Text align="CENTER"><Font family="SYNC_TO_DEVICE" size="19" weight="NORMAL" color="#FFFFFFFF"><Template>%s %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /></Template></Font></Text>
    </PartText>
  </Scene>
</WatchFace>''')

pathlib.Path(__file__).with_name("face").joinpath("res/raw/watchface.xml").write_text("\n".join(out) + "\n", encoding="utf-8")
