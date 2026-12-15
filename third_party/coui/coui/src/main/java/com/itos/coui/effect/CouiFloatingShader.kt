package com.itos.coui.effect

// BaseShader 的非融球 cornerType=4 分支, 不声明关联主体或计算 pair。
internal fun couiFloatingStandaloneShader(): String = FloatingStandaloneShaderSource

// 只复用浮动组件的表面光效, 不接入采样、融球、投影或导数抗锯齿。
internal fun couiFloatingContourShader(): String = FloatingContourShaderSource

private val FloatingStandaloneShaderSource by lazy {
    "#version 300\n" + CouiMaterialShaderFunctions +
        FloatingBaseUniforms + "uniform float u_baseShapeCtxArray[12];\n" + FloatingLightingUniforms +
        FloatingShapeFunctions + FloatingLightingFunctions + FloatingRect + FloatingStandaloneRect +
        "return rectData;}" + FloatingStandaloneMain
}
private val FloatingContourShaderSource by lazy {
    CouiMaterialShaderFunctions + FloatingLightingUniforms + FloatingShapeFunctions +
        FloatingLightingFunctions + FloatingContourMain
}

private const val FloatingBaseUniforms = """
uniform shader u_originShader;
uniform float2 u_size;
uniform float u_alpha;
uniform float uUseMenuLightEdge;
uniform float u_commonArray[12];
layout(color) uniform half4 u_color;
layout(color) uniform half4 u_themeTint;
"""

private const val FloatingLightingUniforms = """
uniform float u_shadowArray[28];
uniform float u_shadowShapeCtxArray[24];
uniform float u_edgeArray[28];
"""

private const val FloatingShapeFunctions = """
struct CommonDataRect{
vec2 halfResolution;
vec2 pos;
vec2 halfSize;
vec2 invScale;
float coner;
float weight;
}
;
struct ShapeResult {
float sdf;
 float mixC;
}
;
struct RectCorner {
float2 center;
float2 halfSize;
float coner;
float weight;
}
;
const float EPS = 1e-6;
const float PI = 3.1415926;
const float ANTIALIASING = 2.0;
const float BLEND_EDGE_FADE_RANGE_X = 0.0;
const float BLEND_EDGE_FADE_RANGE_Y = 5.0;
const float BLEND_SHAPE_CHANGE = 5.0;
const float BLEND_EDGE_FADE = 50.0;
const float BLEND_STRENGTH_SMOOTH = 26.0;
const float BLEND_STRENGTH = 25.0;
const float BLEND_COLOR_SPEED_PIXEL = 20.0;
const float BLEND_COLOR_RANGE = 50.0;
const float BLEND_COLOR_FADE = 0.883;
const float BLEND_PROCESS_CONTROL = 0.3;
const float BLEND_ARC_END = 0.85;
const float BLEND_ARC_START = 1.0;
const float BLEND_ARC_RANGE = 12.5;
float RBox(float2 p,float2 b,float r){
float2 q=abs(p)-b+r;
return min(max(q.x,q.y),0.)+length(max(q,0.))-r;
}
struct ShapeCtx{
float2 halfSize;
float weight;
float r;
bool isVert;
float2 hs;
float a;
float kMaxEff;
float xBandEff;
float yBandEff;
float transitionPixels;
}
;
const float DEFAULT_TRANSITION_PIXELS = 4.0;
const float kAbs = 1.0;
const float rRef = 80.0;
const float kMax = 26.6;
const float junctionXBand = 70.0;
const float junctionYBand = 60.0;
const float junctionPower = 1.0;
float smoothAbs(float x, float k) {
return sqrt(x * x + k * k);
}
float smoothMaxSqrt(float a, float b, float k) {
float d = a - b;
return 0.5 * (a + b + sqrt(d * d + k * k));
}
ShapeCtx shapeCtxFromValues(float2 halfSize, float weight, float r, float isVert,float2 hs, float a, float kMaxEff,float xBandEff, float yBandEff, float transitionPixels) {
ShapeCtx ctx;
ctx.halfSize = halfSize;
ctx.weight = weight;
ctx.r = r;
ctx.isVert = isVert > 0.5;
ctx.hs = hs;
ctx.a = a;
ctx.kMaxEff = kMaxEff;
ctx.xBandEff = xBandEff;
ctx.yBandEff = yBandEff;
ctx.transitionPixels = transitionPixels;
return ctx;
}
ShapeCtx shapeCtxFromArray(float data[12]) {
return shapeCtxFromValues(float2(data[0], data[1]), data[2], data[3], data[4],float2(data[5], data[6]), data[7], data[8],data[9], data[10], data[11]);
}
ShapeCtx shadowShapeCtxFromArray(float data[24], int offset) {
// 调用只使用两组固定槽位; 常量下标同时支持不含 ES3 特性的表面 Shader。
if (offset == 0) {
return shapeCtxFromValues(float2(data[0], data[1]), data[2], data[3], data[4], float2(data[5], data[6]), data[7], data[8], data[9], data[10], data[11]);
}
return shapeCtxFromValues(float2(data[12], data[13]), data[14], data[15], data[16], float2(data[17], data[18]), data[19], data[20], data[21], data[22], data[23]);
}
float sdCapsule(float2 pLocal, ShapeCtx ctx, inout float zoneCap) {
float2 pl = ctx.isVert ? pLocal.yx : pLocal;
float2 q = float2(smoothAbs(pl.x, kAbs), smoothAbs(pl.y, kAbs));
float r = ctx.hs.y;
zoneCap = abs(pl.x) - ctx.a;
float s = q.x - ctx.a;
float xHard = max(s, 0.0);
float xSoft = (ctx.kMaxEff > 0.0) ? smoothMaxSqrt(s, 0.0, ctx.kMaxEff) : xHard;
float wx = 1.0 - smoothstep(0.0, max(ctx.xBandEff, 1e-3), abs(s));
float wy = smoothstep(r - max(ctx.yBandEff, 1e-3), r, q.y);
float w = clamp(wx * wy, 0.0, 1.0);
float x = mix(xHard, xSoft, w);
return length(float2(x, q.y)) - r;
}
float powFast(float x, float n) {
x = max(x, 1e-8);
return exp2(log2(x) * n);
}
float lpNorm(float2 v, float n) {
v = abs(v);
if (n < 2.0 + EPS) {
return length(v);
}
float m = max(v.x, v.y);
if (m < 1e-8) return 0.0;
float2 u = v / m;
float s = powFast(u.x, n) + powFast(u.y, n);
return m * exp2(log2(max(s, EPS)) / n);
}
float sdRoundRect(float2 p, float2 halfSize, float r, float n, inout float2 q) {
q = abs(p) - halfSize + float2(r);
float dCorner = lpNorm(max(q, 0.0), n);
if (q.x > 0.0 && q.y > 0.0) return dCorner - r;
else return max(q.x, q.y) - r;
}
float smoothSdfD(float2 p, ShapeCtx ctx, inout float aaFactor){
float rectSdf = 0.0;
float cornerZone = 0.0;
float2 qRect = float2(0.0, 0.0);
float transitionPixels = DEFAULT_TRANSITION_PIXELS;
if (ctx.weight  < 2.0) {
transitionPixels = ctx.transitionPixels;
float zoneCap = 0.0;
if(ctx.weight  > 1.005){
float t = smoothstep(2.0, 1.0, ctx.weight);
float dG2 = sdRoundRect( p, ctx.halfSize, ctx.r, 2.0, qRect);
float zoneG2 = min(qRect.x, qRect.y);
float dCapsule = sdCapsule( p, ctx, zoneCap);
rectSdf = mix(dG2, dCapsule, t);
cornerZone = mix(zoneG2, zoneCap, t);
}
 else {
rectSdf = sdCapsule( p, ctx, zoneCap);
cornerZone = zoneCap;
}
}
 else {
rectSdf = sdRoundRect( p, ctx.halfSize, ctx.r, ctx.weight, qRect);
cornerZone = min(qRect.x, qRect.y);
}
aaFactor = smoothstep(-transitionPixels - 2.0, -transitionPixels * 0.2, cornerZone);
return rectSdf;
}
"""

private const val FloatingLightingFunctions = CouiEdgeColorFunctions + """
float random(float2 st){
return fract(sin(dot(st.yx,float2(79.1214,78.233)))*43760.5453);
}
float softLight(float A,float B){
float l=B-(1.-2.*A)*B*(1.-B);
float h=B+(2.*A-1.)*(sqrt(B)-B);
return mix(l,h,step(.5,A));
}
float getShadowAlpha(float fadeLine, float fadeSdf, float d, float para1, float para2){
float alpha = smoothstep(fadeLine,0.0,fadeSdf)*smoothstep(fadeLine, 0.0, d);
if(para2>EPS){
alpha = pow(alpha, para1)*para2+(1.0-para2)*alpha;
}
return alpha;
}
half4 blendShadowColor(float2 coords, CommonDataRect rectData, half4 color, float d, bool useMenuLightEdge){
float3 uFadeAlpha = float3(u_shadowArray[3], u_shadowArray[4], u_shadowArray[5]);
float fadeAlpha = 0.0;
vec3 fadeAlphaVec3 = uFadeAlpha;
float gray = clamp((dot(vec3(0.2126, 0.7152, 0.0722), color.rgb) - 0.6) * 1.6, 0.0, 1.0);
fadeAlphaVec3 =  fadeAlphaVec3*(1.0 - gray)*(1.0-gray);
if(all(lessThanEqual(fadeAlphaVec3, vec3(EPS)))){
return color;
}
if(any(greaterThan(fadeAlphaVec3.xy, float2(EPS)))){
float uFadeIn = u_shadowArray[6];
float2 uFadeOffset = float2(u_shadowArray[7], u_shadowArray[8]);
float uFadeInPara1 =  u_shadowArray[11];
float uFadeInPara2 =  u_shadowArray[12];
float2 posNew = (rectData.pos-uFadeOffset);
float fadeLine = uFadeIn*-1.0;
float fadeSdf = fadeLine;
float2 halfSizeFade = float2(u_shadowArray[16], u_shadowArray[17]);
float fadeConerX = u_shadowArray[18];
if(rectData.weight<2.0 || any(greaterThan(abs(posNew), float2(u_shadowArray[24], u_shadowArray[25])))){
float aaFactor = 0.0;
fadeSdf = smoothSdfD(posNew, shadowShapeCtxFromArray(u_shadowShapeCtxArray, 0), aaFactor);
float alpha = getShadowAlpha(fadeLine, fadeSdf, d, uFadeInPara1, uFadeInPara2);
alpha = alpha*(fadeAlphaVec3.x-fadeAlphaVec3.y) + fadeAlphaVec3.y ;
  fadeAlpha = alpha;
}
else{
fadeAlpha = fadeAlphaVec3.y;
}
}
if(fadeAlphaVec3.z>EPS){
float uFadeOut = u_shadowArray[13];
float uFadeOutPara1 =  u_shadowArray[14];
float uFadeOutPara2 = u_shadowArray[15];
float fadeConerY = u_shadowArray[20];
float fadeLine =  uFadeOut *-1.0;
float fadeSdf = fadeLine;
if(rectData.weight<2.0 || any(greaterThan(abs(rectData.pos), float2(u_shadowArray[26], u_shadowArray[27])))){
if(u_shadowArray[22] > 0.5){
fadeSdf = d;
}
else{
float aaFactor = 0.0;
fadeSdf = smoothSdfD(rectData.pos, shadowShapeCtxFromArray(u_shadowShapeCtxArray, 12), aaFactor);
}
float alpha = getShadowAlpha(fadeLine, fadeSdf, d, uFadeOutPara1, uFadeOutPara2);
alpha *= fadeAlphaVec3.z ;
fadeAlpha = mix(fadeAlpha, 1.0,alpha);
}
}
if(fadeAlpha > EPS){
float2 uvPos=coords.xy*0.000925;
float n=clamp((random(uvPos)-.5)*0.008+.5,0.,1.);
fadeAlpha=clamp(softLight(n,fadeAlpha),0.0,1.0);
}
float3 uFadeColor = float3(u_shadowArray[0], u_shadowArray[1], u_shadowArray[2]);
half4 fadeColor = half4(uFadeColor, fadeAlpha);
// 菜单式内晕按覆盖率混色，避免直接叠亮后截断高光。
if (!useMenuLightEdge) fadeColor.rgb += color.rgb;
return half4(clamp(mix(color.rgb, fadeColor.rgb, fadeColor.a), 0.0,1.0),1.0);
}
float getDis(float2 pos,float2 halfsize){
float2 rect=abs(pos-halfsize);
return rect.x+rect.y;
}
half4 blendEdge(CommonDataRect rectData, half4 color, half4 rawColor, float d, bool useMenuLightEdge){
float2 uRectLineAlpha = float2(u_edgeArray[7], u_edgeArray[8]);
if(all(lessThanEqual(uRectLineAlpha, float2(EPS)))){
return color;
}
float2 uRectLineNear = float2(u_edgeArray[3], u_edgeArray[4]);
float2 uRectLineFar = float2(u_edgeArray[5], u_edgeArray[6]);
if(d<-u_edgeArray[27]){
return color;
}
float3 uRectLineColor = float3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);
float uRectLinePara1 = u_edgeArray[14];
float uRectLinePara2 = u_edgeArray[15];
float distanceAll = u_edgeArray[16];
float2 halfSize = rectData.halfSize;
float2 dirPos= normalize(rectData.pos);
float2 dirAbsPos = abs(dirPos);
float2 posN = min(float2(dirAbsPos.xy*halfSize.yx/max(float2(.001),dirAbsPos.yx)),halfSize)*sign(dirPos);
float2 halfSizeSymbol = float2(u_edgeArray[24], u_edgeArray[25]);
float flag = u_edgeArray[19]*dot(halfSizeSymbol,posN);
float disPoint = u_edgeArray[18];
float disPos = getDis(posN,halfSize);
float distanceNear = mix(disPoint+disPos,abs(disPoint-disPos),step(0.,flag));
distanceNear=min(u_edgeArray[26]-distanceNear,distanceNear);
float lineNearAlpha = uRectLineAlpha.x*smoothstep(u_edgeArray[20], u_edgeArray[21], distanceNear);
float lineFarAlpha = uRectLineAlpha.y*smoothstep(u_edgeArray[22], u_edgeArray[23], distanceAll-distanceNear);
float lineNearSdf=smoothstep(-uRectLineNear.y,-uRectLineNear.x,d);
float lineFarSdf=smoothstep(-uRectLineFar.y,-uRectLineFar.x,d);
if(uRectLinePara2 > EPS){
lineNearSdf = pow(lineNearSdf, uRectLinePara1)*uRectLinePara2+(1.0-uRectLinePara2)*lineNearSdf;
lineFarSdf = pow(lineFarSdf, uRectLinePara1)*uRectLinePara2+(1.0-uRectLinePara2)*lineFarSdf;
}
float rimWidth = u_edgeArray[9];
if (rimWidth > 0.0) {
    // 深色玻璃只在上沿最外圈补足高光，往内接回原有的柔和衰减。
    lineFarSdf = mix(1.0, 0.6 * lineFarSdf, smoothstep(0.0, rimWidth, -d));
}
lineNearAlpha*=lineNearSdf;
lineFarAlpha*=lineFarSdf;
float lineAlpha = clamp(lineNearAlpha+lineFarAlpha,0.,1.);
if (useMenuLightEdge) rawColor = lightEdgeReferenceColor(rawColor);
return mix(color, couiEdgeColor(rawColor, uRectLineColor, useMenuLightEdge), lineAlpha);
}

"""

private const val FloatingContourMain = """
uniform float u_commonArray[8];
uniform float u_baseShapeCtxArray[12];
uniform float4 uSurfaceColor;
uniform float uEffectAlpha;
half4 main(float2 fragCoord) {
    CommonDataRect rectData;
    float2 coords = float2(fragCoord.x, u_commonArray[1] * 2.0 - fragCoord.y);
    rectData.halfResolution = float2(u_commonArray[0], u_commonArray[1]);
    rectData.pos = coords - rectData.halfResolution;
    rectData.halfSize = float2(u_commonArray[4], u_commonArray[5]);
    rectData.invScale = float2(1.0);
    rectData.coner = u_commonArray[6];
    rectData.weight = u_commonArray[7];
    float aaFactor = 0.0;
    float d = smoothSdfD(rectData.pos, shapeCtxFromArray(u_baseShapeCtxArray), aaFactor);
    half4 surface = half4(uSurfaceColor.rgb, 1.0);
    half4 color = blendShadowColor(coords, rectData, surface, d, false);
    if (dot(rectData.pos, rectData.pos) >= EPS) {
        color = blendEdge(rectData, color, surface, d, false);
    }
    color.rgb = mix(surface.rgb, clamp(color.rgb, 0.0, 1.0), uEffectAlpha);
    return half4(color.rgb * uSurfaceColor.a, uSurfaceColor.a);
}
"""

private const val FloatingColor = """
if(shape < EPS){
return half4(0.0);
}
half4 originCol = u_originShader.eval(min(max(position, float2(2.0)), u_size));
half4 outputCol = clamp(vec4(originCol.rgb/max(originCol.a, EPS), 1.0), 0.0, 1.0);
half4 rawCol = outputCol;
outputCol = mix(outputCol, half4(u_color.rgb, 1.0), u_color.a);
bool useMenuLightEdge = uUseMenuLightEdge > 0.5;
outputCol = blendShadowColor(coords, rectData, outputCol, sdf, useMenuLightEdge);
outputCol = blendEdge(rectData, outputCol, rawCol, sdf, useMenuLightEdge);
outputCol = clamp(outputCol, 0.0, 1.0);
// 只染材质与背景光效, 在覆盖率之前处理, 不填充透明区域或影响前景。
if(u_themeTint.a > 0.0){
outputCol.rgb = applyCouiThemeTint(outputCol.rgb, u_themeTint);
}
outputCol *= shape*originCol.a;
outputCol.rgb = clamp(outputCol.rgb, vec3(0.0), vec3(outputCol.a));
return outputCol * u_alpha;
}

"""

private const val FloatingStandaloneMain = """
half4 main(float2 position) {
float2 coords = float2(position.x, u_commonArray[10]-position.y);
CommonDataRect rectData = getCommonDataRect(coords);
float aaFactor = 1.0;
float sdf = smoothSdfD(rectData.pos, shapeCtxFromArray(u_baseShapeCtxArray), aaFactor);
float pixelWidth = fwidth(sdf);
float aa = max(EPS, mix(EPS, pixelWidth, aaFactor));
if (u_edgeArray[9] > 0.0) {
    // 深色玻璃只在上沿平滑直边与圆角的接缝，到侧边时恢复原覆盖率。
    float fromTop = rectData.halfSize.y - rectData.pos.y;
    float top = 1.0 - smoothstep(0.0, max(1.0, rectData.coner), fromTop);
    aa = mix(aa, 0.65 * pixelWidth, top);
}
float shape = smoothstep(aa, -aa, sdf);
""" + FloatingColor

private const val FloatingRect = """
CommonDataRect getCommonDataRect(float2 coords) {
CommonDataRect rectData;
rectData.halfResolution = vec2(u_commonArray[0], u_commonArray[1]);

"""

private const val FloatingStandaloneRect = """
rectData.invScale = vec2(u_commonArray[8], u_commonArray[9]);
rectData.pos = (coords.xy - vec2(u_commonArray[2], u_commonArray[3])) * rectData.invScale;
rectData.halfSize = vec2(u_commonArray[4], u_commonArray[5]);
rectData.coner = u_commonArray[6];
rectData.weight = u_commonArray[7];
"""
