"""Writes windows/MicBridge/Themes/<Name>.xaml: one resource dictionary per theme.

Every theme defines the same keys, so the window can use them with DynamicResource and
switch themes at runtime. The colours match the phone (android/.../ui/Theme.kt).

    python tools/make_wpf_themes.py
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'windows', 'MicBridge', 'Themes')

# id, file, base colours (#AARRGGBB or #RRGGBB), kind, radius, font, light?
THEMES = {
    'dark': dict(file='Dark', kind='flat', r=16, font='Segoe UI', light=False,
                 bg='#0E1014', side='#0A0C10', surface='#161A21', high='#1F242E', outline='#2A303B', accent='#8B7CFF',
                 onAccent='#0E1014', live='#3DDC97', warn='#FFB547', danger='#FF5C6C', text='#F2F4F8', text2='#A3ABB9',
                 muted='#7F8796'),
    'light': dict(file='Light', kind='flat', r=16, font='Segoe UI', light=True,
                  bg='#F0F2F6', side='#E5E8EE', surface='#FFFFFF', high='#E9ECF2', outline='#D7DBE4', accent='#5B4BD6',
                  onAccent='#FFFFFF', live='#087A50', warn='#A04A06', danger='#C8243F', text='#151821', text2='#4F5869',
                  muted='#5F687A'),
    'xmas': dict(file='Christmas', kind='flat', r=16, font='Segoe UI', light=False, snow=True,
                 bg='#0F1522', side='#0C111C', surface='#161E2D', high='#1D2738', outline='#2A3548', accent='#D7B56D',
                 onAccent='#1C170D', live='#6DB58C', warn='#8FB9D6', danger='#D9707A', text='#EEF1F6', text2='#AEB8C8',
                 muted='#7F8AA0'),
    'summer': dict(file='Summer', kind='flat', r=18, font='Segoe UI', light=True, summer=True,
                   bg='#FFF7EA', side='#FFEFD3', surface='#FFFFFF', high='#FFEACB', outline='#F0D6A8', accent='#0A7C86',
                   onAccent='#FFFFFF', live='#1F8A4C', warn='#B0520A', danger='#C8323C', text='#2B2118', text2='#664F3A',
                   muted='#76604A'),
    'indigo': dict(file='Indigo', kind='flat', r=8, font='Segoe UI', light=False,
                   bg='#2B2D33', side='#1F2024', surface='#313339', high='#3A3C43', outline='#43464D', accent='#5160E6',
                   onAccent='#FFFFFF', live='#2BAA60', warn='#EEB23A', danger='#EE5A5E', text='#F2F3F5', text2='#C1C5CC',
                   muted='#A3A9B2'),
    'glass': dict(file='Glass', kind='glass', r=24, font='Segoe UI', light=False,
                  bg='#05070D', side='#12FFFFFF', surface='#1CFFFFFF', high='#2EFFFFFF', outline='#42FFFFFF', accent='#0A84FF',
                  onAccent='#FFFFFF', live='#30D158', warn='#FFD60A', danger='#FF6961', text='#FFFFFF', text2='#CCFFFFFF',
                  muted='#B3FFFFFF'),
    'aero': dict(file='Aero', kind='aero', r=4, font='Segoe UI', light=True,
                 bg='#F3F6FA', side='#E9F0F8', surface='#FFFFFF', high='#F0F0F0', outline='#D5DFE5', accent='#2B79C2',
                 onAccent='#FFFFFF', live='#06B025', warn='#B8650A', danger='#C42B1C', text='#1E1E1E', text2='#4A5866',
                 muted='#56636F'),
    'amber': dict(file='Amber', kind='hud', r=0, font='Trebuchet MS', light=False,
                  bg='#000000', side='#000000', surface='#12FFA000', high='#24FFA000', outline='#4DFFA000', accent='#FFA000',
                  onAccent='#000000', live='#FFA000', warn='#FF6A00', danger='#FF3B1F', text='#F4D7A4', text2='#D9A65C',
                  muted='#B98B48'),
    'olive': dict(file='Olive', kind='classic', r=0, font='Tahoma', light=False,
                  bg='#4C5844', side='#3E4637', surface='#3E4637', high='#4C5844', outline='#282E22', accent='#C4B550',
                  onAccent='#FFFFFF', live='#A6C46A', warn='#E8C547', danger='#E07B5F', text='#D8DED3', text2='#AEB6A4',
                  muted='#A9B1A0', bevelLight='#889180', bevelDark='#292C21', select='#7F7429'),
    'navy': dict(file='Navy', kind='steam', r=3, font='Arial', light=False,
                 bg='#1B2838', side='#171A21', surface='#3D000000', high='#2A475E', outline='#12FFFFFF', accent='#66C0F4',
                 onAccent='#0E1A26', live='#5BA32B', warn='#E8734F', danger='#E0594A', text='#C7D5E0', text2='#8F98A0',
                 muted='#7D8A96'),
    'pixel': dict(file='Pixel', kind='launcher', r=4, font='Segoe UI', light=False, banner=True,
                  bg='#262626', side='#1E1E1F', surface='#313233', high='#48494A', outline='#1A1A1B', accent='#3C8527',
                  onAccent='#FFFFFF', live='#52A535', warn='#E9B23C', danger='#E64F4F', text='#FFFFFF', text2='#B1B2B5',
                  muted='#A2A3A6'),
}

TRANSPARENT = '#00000000'


def alpha(color, a):
    """#RRGGBB (or #AARRGGBB) with a new alpha byte."""
    rgb = color[-6:]
    return '#%02X%s' % (a, rgb)


def solid(c):
    return ('solid', c)


def vgrad(*stops, absolute_end=None):
    return ('v', stops, absolute_end)


def hgrad(*stops):
    return ('h', stops, None)


def radial(cx, cy, rx, ry, *stops):
    return ('radial', (cx, cy, rx, ry), stops)


def brush_xaml(key, b):
    kind = b[0]
    if kind == 'solid':
        return f'    <SolidColorBrush x:Key="{key}" Color="{b[1]}" />'
    if kind in ('v', 'h'):
        stops, end = b[1], b[2]
        if kind == 'v' and end is not None:
            head = f'    <LinearGradientBrush x:Key="{key}" StartPoint="0,0" EndPoint="0,{end}" MappingMode="Absolute">'
        elif kind == 'v':
            head = f'    <LinearGradientBrush x:Key="{key}" StartPoint="0,0" EndPoint="0,1">'
        else:
            head = f'    <LinearGradientBrush x:Key="{key}" StartPoint="0,0" EndPoint="1,0">'
        body = ''.join(f'\n        <GradientStop Color="{c}" Offset="{o}" />' for o, c in stops)
        return head + body + '\n    </LinearGradientBrush>'
    if kind == 'radial':
        (cx, cy, rx, ry), stops = b[1], b[2]
        head = (f'    <RadialGradientBrush x:Key="{key}" Center="{cx},{cy}" GradientOrigin="{cx},{cy}" '
                f'RadiusX="{rx}" RadiusY="{ry}">')
        body = ''.join(f'\n        <GradientStop Color="{c}" Offset="{o}" />' for o, c in stops)
        return head + body + '\n    </RadialGradientBrush>'
    raise ValueError(kind)


def tokens(t):
    k = t['kind']
    light = t['light']
    r = t['r']
    B = {}  # brushes
    V = {}  # other values: (xaml type, value)

    # ---------------------------------------------------------------- defaults (flat look)
    B['WindowBgBrush'] = solid(t['bg'])
    B['BgBrush'] = solid(t['bg'])
    B['SideBrush'] = solid(t['side'])
    B['SideBorderBrush'] = solid(t['outline'])
    B['TitleBarBrush'] = solid(t['side'])
    B['TitleGlossBrush'] = solid(TRANSPARENT)
    B['TitleTextBrush'] = solid(t['text'])
    B['CaptionBrush'] = solid(t['text2'])
    B['WindowBorderBrush'] = solid(t['outline'])
    B['SurfaceBrush'] = solid(t['surface'])
    B['SurfaceHighBrush'] = solid(t['high'])
    B['OutlineBrush'] = solid(t['outline'])
    B['CardBorderBrush'] = solid(TRANSPARENT)
    B['AccentBrush'] = solid(t['accent'])
    B['OnAccentBrush'] = solid(t['onAccent'])
    B['LiveBrush'] = solid(t['live'])
    B['WarnBrush'] = solid(t['warn'])
    B['DangerBrush'] = solid(t['danger'])
    B['TextPrimaryBrush'] = solid(t['text'])
    B['TextSecondaryBrush'] = solid(t['text2'])
    B['TextMutedBrush'] = solid(t['muted'])
    B['BrandBrush'] = solid(t['text'])
    B['DangerSoftBrush'] = solid(alpha(t['danger'], 0x2E))
    B['WarnSoftBrush'] = solid(alpha(t['warn'], 0x24 if light else 0x1F))
    B['AccentSoftBrush'] = solid(alpha(t['accent'], 0x26))
    B['LiveSoftBrush'] = solid(alpha(t['live'], 0x26))
    B['ScrollThumbBrush'] = solid('#40000000' if light else '#33FFFFFF')
    B['HeadBrush'] = solid(t['text'])
    B['SectionBrush'] = solid(t['text2'])
    B['LinkBrush'] = solid(t['accent'])
    B['PrimaryBrush'] = solid(t['accent'])
    B['PrimaryTextBrush'] = solid(t['onAccent'])
    B['PrimaryBorderBrush'] = solid(TRANSPARENT)
    B['SecondaryBrush'] = solid(t['high'])
    B['SecondaryTextBrush'] = solid(t['text'])
    B['SecondaryBorderBrush'] = solid(TRANSPARENT)
    B['PrimaryBevelTLBrush'] = solid(TRANSPARENT)
    B['PrimaryBevelBRBrush'] = solid(TRANSPARENT)
    B['SecondaryBevelTLBrush'] = solid(TRANSPARENT)
    B['SecondaryBevelBRBrush'] = solid(TRANSPARENT)
    B['CardBevelTLBrush'] = solid(TRANSPARENT)
    B['CardBevelBRBrush'] = solid(TRANSPARENT)
    B['TileBrush'] = solid(t['high'])
    B['TileTextBrush'] = solid(t['accent'])
    B['TileBorderBrush'] = solid(TRANSPARENT)
    B['NavTextBrush'] = solid(t['text2'])
    B['NavActiveTextBrush'] = solid(t['text'])
    B['NavActiveBrush'] = solid(t['high'])
    B['NavActiveBorderBrush'] = solid(TRANSPARENT)
    B['NavIndicatorBrush'] = solid(TRANSPARENT)
    B['NavHoverBrush'] = solid('#0D000000' if light else '#0FFFFFFF')
    B['NavHintBrush'] = solid('#8C8C8C')
    B['FieldBrush'] = solid(t['high'])
    B['FieldBorderBrush'] = solid(t['outline'])
    B['ToggleOnBrush'] = solid(t['accent'])
    B['ToggleOffBrush'] = solid(t['high'])
    B['ToggleOnBorderBrush'] = solid(TRANSPARENT)
    B['ToggleOffBorderBrush'] = solid(t['outline'])
    B['KnobOnBrush'] = solid(t['onAccent'])
    B['KnobOffBrush'] = solid(t['muted'])
    B['PanelBrush'] = solid(t['high'])
    B['MeterTrackBrush'] = solid(t['high'])
    B['EdgeBrush'] = solid(t.get('bevelLight', t['outline']))  # classic tabs and bars
    B['MuteOnBrush'] = solid(t['warn'])
    B['MuteOnTextBrush'] = solid('#111111')
    B['OverlayBrush'] = solid('#8C000000')
    B['DialogBrush'] = solid(t['surface'] if not t['surface'].startswith('#') or len(t['surface']) == 7 else t['bg'])

    def thick(v):
        return ('Thickness', v)

    V['CardBorderThickness'] = thick('0')
    V['ButtonBorderThickness'] = thick('0')
    V['ButtonBevelTLThickness'] = thick('0')
    V['ButtonBevelBRThickness'] = thick('0')
    V['CardBevelTLThickness'] = thick('0')
    V['CardBevelBRThickness'] = thick('0')
    V['TileBorderThickness'] = thick('0')
    V['ToggleBorderThickness'] = thick('1')
    V['NavActiveBorderThickness'] = thick('0')
    V['SideMargin'] = thick('0')
    V['SideBorderThickness'] = thick('0,0,1,0')
    V['SideRadius'] = ('CornerRadius', '0')
    V['CardRadius'] = ('CornerRadius', str(r))
    V['ButtonRadius'] = ('CornerRadius', str(r if r <= 12 else 12))
    V['SmallRadius'] = ('CornerRadius', str(max(0, r - 6)))
    V['NavRadius'] = ('CornerRadius', str(max(0, r - 8)))
    V['ToggleRadius'] = ('CornerRadius', '0' if r <= 3 else '12')
    V['KnobRadius'] = ('CornerRadius', '0' if r <= 3 else '9')
    V['AppFont'] = ('FontFamily', t['font'] + ', Segoe UI')
    V['H1Size'] = ('sys:Double', '28')
    V['TitleSize'] = ('sys:Double', '14')
    V['BodySize'] = ('sys:Double', '13')
    V['SectionSize'] = ('sys:Double', '12')
    V['NavSize'] = ('sys:Double', '14')
    V['HeadWeight'] = ('FontWeight', 'Bold')
    V['SectionWeight'] = ('FontWeight', 'SemiBold')
    V['NavWeight'] = ('FontWeight', 'SemiBold')
    V['HeadUpper'] = ('sys:Boolean', 'False')
    V['SectionUpper'] = ('sys:Boolean', 'True')
    V['NavUpper'] = ('sys:Boolean', 'False')
    V['SideWidth'] = ('sys:Double', '232')
    V['NavLabelMinWidth'] = ('sys:Double', '0')
    V['NavHeight'] = ('sys:Double', '44')
    V['HeadEffect'] = ('null', None)
    V['NavActiveEffect'] = ('null', None)

    vis = {
        'SwitchVisibility': True, 'CheckVisibility': False, 'SideNavVisibility': True, 'TabNavVisibility': False,
        'NavIconVisibility': True, 'NavHintVisibility': False, 'HudVisibility': False, 'AeroVisibility': False,
        'NotAeroVisibility': True, 'BannerVisibility': False, 'NotBannerVisibility': True, 'GlassVisibility': False,
        'SummerVisibility': bool(t.get('summer')), 'SnowVisibility': bool(t.get('snow')), 'ClassicVisibility': False,
    }

    # ---------------------------------------------------------------- per look
    if t.get('summer'):
        B['WindowBgBrush'] = ('layered_summer',)  # sunny corner, drawn in write()
    if t.get('snow'):
        # Christmas: the night and the house (ChristmasScene.cs) show a little through the cards and the side menu
        B['SurfaceBrush'] = solid('#DB' + t['surface'][1:])
        B['SideBrush'] = solid('#E6' + t['side'][1:])

    if k == 'glass':
        # glass lit from above with a bright rim, and a sidebar that floats like on a modern Mac
        B['SideBrush'] = vgrad((0, '#33FFFFFF'), (1, '#14FFFFFF'))
        B['SideBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        V['SideMargin'] = thick('10,10,0,10')
        V['SideBorderThickness'] = thick('1')
        V['SideRadius'] = ('CornerRadius', '22')
        B['SurfaceBrush'] = vgrad((0, '#33FFFFFF'), (1, '#14FFFFFF'))
        B['TitleBarBrush'] = solid('#0FFFFFFF')
        B['CaptionBrush'] = solid('#D9FFFFFF')
        B['WindowBorderBrush'] = solid('#42FFFFFF')
        B['CardBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        V['CardBorderThickness'] = thick('1')
        B['PrimaryBrush'] = vgrad((0, '#F05AA8FF'), (0.55, '#E00A84FF'), (1, '#E00A84FF'))
        B['PrimaryTextBrush'] = solid('#FFFFFF')
        B['PrimaryBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        B['SecondaryBrush'] = vgrad((0, '#33FFFFFF'), (1, '#14FFFFFF'))
        B['SecondaryTextBrush'] = solid('#FFFFFF')
        B['SecondaryBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        V['ButtonBorderThickness'] = thick('1')
        # half the button height: a true capsule (a huge radius makes WPF draw an oval)
        V['ButtonRadius'] = ('CornerRadius', '20')
        V['BigButtonRadius'] = ('CornerRadius', '29')
        B['TileBrush'] = solid('#29FFFFFF')
        B['TileTextBrush'] = solid('#FFFFFF')
        B['TileBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        V['TileBorderThickness'] = thick('1')
        V['SmallRadius'] = ('CornerRadius', '12')
        B['NavTextBrush'] = solid('#D1FFFFFF')
        B['NavActiveTextBrush'] = solid('#FFFFFF')
        B['NavActiveBrush'] = solid('#2EFFFFFF')
        B['NavActiveBorderBrush'] = vgrad((0, '#A6FFFFFF'), (0.45, '#1FFFFFFF'), (1, '#47FFFFFF'))
        V['NavActiveBorderThickness'] = thick('1')
        V['NavRadius'] = ('CornerRadius', '22')
        B['FieldBrush'] = solid('#40000000')
        B['FieldBorderBrush'] = solid('#4DFFFFFF')
        B['ToggleOnBrush'] = solid('#30D158')
        B['ToggleOffBrush'] = solid('#38FFFFFF')
        B['ToggleOffBorderBrush'] = solid(TRANSPARENT)
        B['KnobOnBrush'] = solid('#FFFFFF')
        B['KnobOffBrush'] = solid('#FFFFFF')
        B['SectionBrush'] = solid('#C7FFFFFF')
        V['SectionUpper'] = ('sys:Boolean', 'False')
        V['SectionSize'] = ('sys:Double', '13')
        B['LinkBrush'] = solid('#FFFFFF')
        B['PanelBrush'] = solid('#29FFFFFF')
        B['MeterTrackBrush'] = solid('#33000000')
        B['DialogBrush'] = solid('#F21A1D2A')
        vis['GlassVisibility'] = True

    elif k == 'aero':
        B['WindowBgBrush'] = vgrad((0, '#FFFFFF'), (1, '#F1F5FA'))
        B['SideBrush'] = vgrad((0, '#F4F8FC'), (1, '#E3ECF6'))
        B['SideBorderBrush'] = solid('#C9D6E5')
        B['TitleBarBrush'] = hgrad((0, '#8FB5DB'), (0.45, '#B2CDE8'), (0.7, '#9DBFE1'), (1, '#7FA8D3'))
        B['TitleGlossBrush'] = vgrad((0, '#8CFFFFFF'), (0.46, '#2EFFFFFF'), (0.54, '#00FFFFFF'), (1, '#00FFFFFF'))
        B['TitleTextBrush'] = solid('#000000')
        B['CaptionBrush'] = solid('#1E395B')
        B['WindowBorderBrush'] = solid('#4D6F92')
        B['CardBorderBrush'] = solid('#D5DFE5')
        V['CardBorderThickness'] = thick('1')
        B['PrimaryBrush'] = vgrad((0, '#EAF6FD'), (0.49, '#D9F0FC'), (0.5, '#BEE6FD'), (1, '#A7D9F5'))
        B['PrimaryTextBrush'] = solid('#000000')
        B['PrimaryBorderBrush'] = solid('#3C7FB1')
        B['SecondaryBrush'] = vgrad((0, '#F2F2F2'), (0.49, '#EBEBEB'), (0.5, '#DDDDDD'), (1, '#CFCFCF'))
        B['SecondaryTextBrush'] = solid('#000000')
        B['SecondaryBorderBrush'] = solid('#707070')
        V['ButtonBorderThickness'] = thick('1')
        B['PrimaryBevelTLBrush'] = solid('#BFFFFFFF')
        B['SecondaryBevelTLBrush'] = solid('#CCFFFFFF')
        V['ButtonBevelTLThickness'] = thick('1')
        V['ButtonRadius'] = ('CornerRadius', '3')
        B['TileBrush'] = vgrad((0, '#FDFEFF'), (1, '#E4EEF9'))
        B['TileTextBrush'] = solid('#2B79C2')
        B['TileBorderBrush'] = solid('#B9D1EA')
        V['TileBorderThickness'] = thick('1')
        V['SmallRadius'] = ('CornerRadius', '3')
        B['NavTextBrush'] = solid('#1E1E1E')
        B['NavActiveTextBrush'] = solid('#1E1E1E')
        B['NavActiveBrush'] = vgrad((0, '#E5F3FB'), (1, '#C4E3F7'))
        B['NavActiveBorderBrush'] = solid('#7DA2CE')
        V['NavActiveBorderThickness'] = thick('1')
        B['NavHoverBrush'] = solid('#1A7DA2CE')
        V['NavRadius'] = ('CornerRadius', '3')
        V['NavWeight'] = ('FontWeight', 'Normal')
        V['NavHeight'] = ('sys:Double', '32')
        B['HeadBrush'] = solid('#1E395B')
        V['HeadWeight'] = ('FontWeight', 'Normal')
        B['SectionBrush'] = solid('#1E395B')
        V['SectionWeight'] = ('FontWeight', 'Normal')
        V['SectionUpper'] = ('sys:Boolean', 'False')
        V['SectionSize'] = ('sys:Double', '13')
        V['H1Size'] = ('sys:Double', '22')
        V['TitleSize'] = ('sys:Double', '13')
        V['BodySize'] = ('sys:Double', '12.5')
        V['NavSize'] = ('sys:Double', '13')
        B['FieldBrush'] = solid('#FFFFFF')
        B['FieldBorderBrush'] = solid('#ABADB3')
        B['LinkBrush'] = solid('#0066CC')
        B['PanelBrush'] = solid('#FFFFFF')
        B['MuteOnBrush'] = vgrad((0, '#FDE6C8'), (0.49, '#FBD9A8'), (0.5, '#F8C77E'), (1, '#F4B860'))
        vis['SwitchVisibility'] = False
        vis['CheckVisibility'] = True
        vis['AeroVisibility'] = True
        vis['NotAeroVisibility'] = False

    elif k == 'hud':
        B['WindowBgBrush'] = radial(0.2, 0, 0.9, 1.1, (0, '#2B1B05'), (0.62, '#000000'), (1, '#000000'))
        B['TitleBarBrush'] = solid('#000000')
        B['CaptionBrush'] = solid('#D9A65C')
        B['TitleTextBrush'] = solid('#FFA000')
        B['PrimaryBrush'] = solid('#0FFFA000')
        B['PrimaryTextBrush'] = solid('#FFA000')
        B['PrimaryBorderBrush'] = solid('#BFFFA000')
        B['SecondaryBrush'] = solid('#14FFA000')
        B['SecondaryTextBrush'] = solid('#F4D7A4')
        B['SecondaryBorderBrush'] = solid('#40FFA000')
        V['ButtonBorderThickness'] = thick('1')
        B['TileBrush'] = solid('#1AFFA000')
        B['TileTextBrush'] = solid('#FFA000')
        B['NavTextBrush'] = solid('#C27A12')
        B['NavActiveTextBrush'] = solid('#FFD27A')
        B['NavActiveBrush'] = solid(TRANSPARENT)
        B['NavHoverBrush'] = solid('#0FFFA000')
        V['NavSize'] = ('sys:Double', '16')
        V['NavWeight'] = ('FontWeight', 'Bold')
        V['NavUpper'] = ('sys:Boolean', 'True')
        V['NavLabelMinWidth'] = ('sys:Double', '150')
        V['SideWidth'] = ('sys:Double', '360')
        V['NavActiveEffect'] = ('glow', '#FFA000', 14)
        B['HeadBrush'] = solid('#FFA000')
        V['HeadUpper'] = ('sys:Boolean', 'True')
        V['HeadEffect'] = ('glow', '#FFA000', 12)
        B['SectionBrush'] = solid('#FFA000')
        V['SectionWeight'] = ('FontWeight', 'Bold')
        B['FieldBrush'] = solid('#000000')
        B['FieldBorderBrush'] = solid('#73FFA000')
        B['ToggleOnBrush'] = solid('#26FFA000')
        B['ToggleOffBrush'] = solid(TRANSPARENT)
        B['ToggleOnBorderBrush'] = solid('#FFA000')
        B['ToggleOffBorderBrush'] = solid('#59FFA000')
        B['KnobOnBrush'] = solid('#FFA000')
        B['KnobOffBrush'] = solid('#59FFA000')
        B['LinkBrush'] = solid('#FFA000')
        B['MuteOnBrush'] = solid('#FF6A00')
        B['DialogBrush'] = solid('#F0140C02')
        vis['NavIconVisibility'] = False
        vis['NavHintVisibility'] = True
        vis['HudVisibility'] = True

    elif k == 'classic':
        light_, dark_ = t['bevelLight'], t['bevelDark']
        B['TitleBarBrush'] = solid(t['high'])
        B['TitleTextBrush'] = solid(t['text'])
        B['CaptionBrush'] = solid(t['text'])
        B['WindowBorderBrush'] = solid(dark_)
        B['CardBevelTLBrush'] = solid(dark_)
        B['CardBevelBRBrush'] = solid(light_)
        V['CardBevelTLThickness'] = thick('1,1,0,0')
        V['CardBevelBRThickness'] = thick('0,0,1,1')
        B['PrimaryBrush'] = solid(t['high'])
        B['PrimaryTextBrush'] = solid('#E4D86A')
        B['SecondaryBrush'] = solid(t['high'])
        B['SecondaryTextBrush'] = solid(t['text'])
        B['PrimaryBevelTLBrush'] = solid(light_)
        B['PrimaryBevelBRBrush'] = solid(dark_)
        B['SecondaryBevelTLBrush'] = solid(light_)
        B['SecondaryBevelBRBrush'] = solid(dark_)
        V['ButtonBevelTLThickness'] = thick('1,1,0,0')
        V['ButtonBevelBRThickness'] = thick('0,0,1,1')
        B['TileBorderBrush'] = solid(light_)
        V['TileBorderThickness'] = thick('1')
        B['NavTextBrush'] = solid(t['text2'])
        B['NavActiveTextBrush'] = solid('#FFFFFF')
        B['NavActiveBrush'] = solid(t['high'])
        B['NavActiveBorderBrush'] = solid(light_)
        V['NavActiveBorderThickness'] = thick('1,1,1,0')
        B['NavHoverBrush'] = solid('#14FFFFFF')
        V['NavWeight'] = ('FontWeight', 'Normal')
        B['HeadBrush'] = solid(t['text'])
        V['HeadWeight'] = ('FontWeight', 'Normal')
        B['SectionBrush'] = solid(t['accent'])
        V['SectionWeight'] = ('FontWeight', 'Bold')
        V['SectionUpper'] = ('sys:Boolean', 'False')
        V['H1Size'] = ('sys:Double', '20')
        V['TitleSize'] = ('sys:Double', '12.5')
        V['BodySize'] = ('sys:Double', '12')
        V['NavSize'] = ('sys:Double', '12')
        B['FieldBrush'] = solid(t['surface'])
        B['FieldBorderBrush'] = solid(dark_)
        B['ToggleOnBrush'] = solid(t['select'])
        B['ToggleOffBrush'] = solid(t['surface'])
        B['ToggleOnBorderBrush'] = solid(dark_)
        B['ToggleOffBorderBrush'] = solid(dark_)
        B['KnobOnBrush'] = solid(light_)
        B['KnobOffBrush'] = solid(light_)
        B['PanelBrush'] = solid(t['high'])
        B['MuteOnBrush'] = solid(t['select'])
        B['MuteOnTextBrush'] = solid('#FFFFFF')
        vis['SideNavVisibility'] = False
        vis['TabNavVisibility'] = True
        vis['ClassicVisibility'] = True

    elif k == 'steam':
        B['WindowBgBrush'] = vgrad((0, '#2A475E'), (1, '#1B2838'), absolute_end=320)
        B['TitleBarBrush'] = solid('#171A21')
        B['SideBorderBrush'] = solid('#0DFFFFFF')
        B['PrimaryBrush'] = hgrad((0, '#6FA720'), (1, '#4E7F17'))
        B['PrimaryTextBrush'] = solid('#E9F7D3')
        B['SecondaryBrush'] = solid('#2E66C0F4')
        B['SecondaryTextBrush'] = solid('#66C0F4')
        V['ButtonRadius'] = ('CornerRadius', '2')
        B['TileBrush'] = solid('#2466C0F4')
        B['TileTextBrush'] = solid('#66C0F4')
        V['SmallRadius'] = ('CornerRadius', '3')
        B['NavTextBrush'] = solid('#B8C6D3')
        B['NavActiveTextBrush'] = solid('#FFFFFF')
        B['NavActiveBrush'] = hgrad((0, '#4766C0F4'), (1, '#0066C0F4'))
        B['NavIndicatorBrush'] = solid('#66C0F4')
        B['NavHoverBrush'] = solid('#1466C0F4')
        V['NavRadius'] = ('CornerRadius', '0')
        V['NavSize'] = ('sys:Double', '13')
        V['NavWeight'] = ('FontWeight', 'Bold')
        V['NavUpper'] = ('sys:Boolean', 'True')
        B['HeadBrush'] = solid('#FFFFFF')
        V['HeadWeight'] = ('FontWeight', 'Light')
        B['SectionBrush'] = solid('#FFFFFF')
        V['SectionWeight'] = ('FontWeight', 'Normal')
        V['SectionSize'] = ('sys:Double', '13')
        B['FieldBrush'] = solid('#0E1620')
        B['FieldBorderBrush'] = solid('#2A3F55')
        B['LinkBrush'] = solid('#66C0F4')
        B['PanelBrush'] = solid('#2A475E')
        B['MeterTrackBrush'] = solid('#2A475E')
        B['DialogBrush'] = solid('#1B2838')

    elif k == 'launcher':
        B['SideBorderBrush'] = solid('#111111')
        B['CardBorderBrush'] = solid('#1A1A1B')
        V['CardBorderThickness'] = thick('1')
        B['PrimaryBrush'] = solid('#3C8527')
        B['PrimaryTextBrush'] = solid('#FFFFFF')
        B['SecondaryBrush'] = solid('#48494A')
        B['SecondaryTextBrush'] = solid('#FFFFFF')
        B['PrimaryBevelTLBrush'] = solid('#52A535')
        B['PrimaryBevelBRBrush'] = solid('#1D4D13')
        B['SecondaryBevelTLBrush'] = solid('#5E5F60')
        B['SecondaryBevelBRBrush'] = solid('#2B2C2D')
        V['ButtonBevelTLThickness'] = thick('0,2,0,0')
        V['ButtonBevelBRThickness'] = thick('0,0,0,4')
        B['TileBrush'] = solid('#48494A')
        B['TileTextBrush'] = solid('#6CC349')
        V['SmallRadius'] = ('CornerRadius', '4')
        B['NavTextBrush'] = solid('#B1B2B5')
        B['NavActiveTextBrush'] = solid('#FFFFFF')
        B['NavActiveBrush'] = solid('#313233')
        B['NavIndicatorBrush'] = solid('#3C8527')
        V['NavRadius'] = ('CornerRadius', '0')
        B['SectionBrush'] = solid('#B1B2B5')
        V['SectionWeight'] = ('FontWeight', 'Bold')
        B['FieldBrush'] = solid('#1E1E1F')
        B['FieldBorderBrush'] = solid('#5E5F60')
        B['ToggleOnBrush'] = solid('#3C8527')
        B['ToggleOffBrush'] = solid('#48494A')
        B['ToggleOffBorderBrush'] = solid(TRANSPARENT)
        B['KnobOnBrush'] = solid('#FFFFFF')
        B['KnobOffBrush'] = solid('#FFFFFF')
        V['ToggleRadius'] = ('CornerRadius', '4')
        V['KnobRadius'] = ('CornerRadius', '3')
        B['LinkBrush'] = solid('#6CC349')
        B['PanelBrush'] = solid('#313233')
        vis['BannerVisibility'] = True
        vis['NotBannerVisibility'] = False

    V.setdefault('BigButtonRadius', V['ButtonRadius'])

    # ------------------------------------------------------------ motion (Controls/Motion.cs)
    # the voice meter: smooth bar, segments (old themes) or a garland (Christmas)
    tid = t['file']
    segments = {'Amber': 12, 'Olive': 10, 'Pixel': 10, 'Christmas': 16}.get(tid, 0)
    V['MeterSegments'] = ('sys:Int32', str(segments))
    V['MeterBulbs'] = ('sys:Boolean', 'True' if tid == 'Christmas' else 'False')
    off = {'Amber': '#26FFA000', 'Olive': '#282E22', 'Pixel': '#48494A', 'Christmas': '#24FFFFFF'}.get(tid)
    B['MeterOffBrush'] = solid(off) if off else B['MeterTrackBrush']
    vis['SegMeterVisibility'] = segments > 0
    vis['SmoothMeterVisibility'] = segments == 0
    # main themes: a ring around the status icon that brightens with the voice
    vis['VoiceRingVisibility'] = tid in ('Dark', 'Light', 'Indigo', 'Glass')
    B['VoiceRingBrush'] = solid('#E6FFFFFF') if tid == 'Glass' else solid(t['live'])
    V['RingRadius'] = ('CornerRadius', str(int(V['SmallRadius'][1]) + 5))

    for name, on in vis.items():
        V[name] = ('Visibility', 'Visible' if on else 'Collapsed')
    return B, V


def write(theme_id, t):
    B, V = tokens(t)
    lines = [
        f'<!-- Theme "{theme_id}". Generated by tools/make_wpf_themes.py; edit the table there, not this file. -->',
        '<ResourceDictionary xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation"',
        '                    xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"',
        '                    xmlns:sys="clr-namespace:System;assembly=mscorlib">',
    ]
    for key, b in B.items():
        if b[0] == 'layered_summer':
            # sunny corner over the sand colour
            lines.append(f'    <DrawingBrush x:Key="{key}" Stretch="Fill">')
            lines.append('        <DrawingBrush.Drawing>')
            lines.append('            <DrawingGroup>')
            lines.append(f'                <GeometryDrawing Brush="{t["bg"]}" Geometry="M0,0 H1 V1 H0 Z" />')
            lines.append('                <GeometryDrawing Geometry="M0,0 H1 V1 H0 Z">')
            lines.append('                    <GeometryDrawing.Brush>')
            lines.append('                        <RadialGradientBrush Center="0.94,0.03" GradientOrigin="0.94,0.03" RadiusX="0.32" RadiusY="0.42">')
            lines.append('                            <GradientStop Color="#FFE08A" Offset="0" />')
            lines.append('                            <GradientStop Color="#FFEBC0" Offset="0.35" />')
            lines.append('                            <GradientStop Color="#00FFF7EA" Offset="1" />')
            lines.append('                        </RadialGradientBrush>')
            lines.append('                    </GeometryDrawing.Brush>')
            lines.append('                </GeometryDrawing>')
            lines.append('            </DrawingGroup>')
            lines.append('        </DrawingBrush.Drawing>')
            lines.append('    </DrawingBrush>')
        else:
            lines.append(brush_xaml(key, b))
    for key, v in V.items():
        typ = v[0]
        if typ == 'null':
            lines.append(f'    <x:Null x:Key="{key}" />')
        elif typ == 'glow':
            lines.append(f'    <DropShadowEffect x:Key="{key}" Color="{v[1]}" BlurRadius="{v[2]}" ShadowDepth="0" Opacity="0.75" />')
        else:
            lines.append(f'    <{typ} x:Key="{key}">{v[1]}</{typ}>')
    lines.append('</ResourceDictionary>')
    path = os.path.join(OUT, t['file'] + '.xaml')
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines) + '\n')
    return path, set(B) | set(V)


def main():
    keysets = []
    for theme_id, t in THEMES.items():
        path, keys = write(theme_id, t)
        keysets.append(keys)
        print('wrote', os.path.relpath(path, ROOT))
    assert all(k == keysets[0] for k in keysets), 'every theme must define the same keys'


if __name__ == '__main__':
    main()
