package com.eth3rain.customtailoring.ui.agent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.render3d.*
import com.eth3rain.customtailoring.domain.Fabric

@Composable private fun <T> Choices(items:List<T>,value:T,title:(T)->String,set:(T)->Unit){
 Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
    items.forEach{ x->FilterChip(x==value,{set(x)},{Text(title(x))}) }
 }
}
@Composable internal fun OutfitEdit(f:FittingSession,apply:(FittingSession)->Unit){
 var open by remember{mutableStateOf(false)}
 OutlinedButton({open=true}){Text("上下装微调")}
 if(!open)return
 var draft by remember(f){mutableStateOf(f)}
 var kind by remember(f){mutableStateOf(f.lower.kind)}
 var len by remember(f){mutableStateOf(f.lower.length.toString())}
 var width by remember(f){mutableStateOf(f.lower.opening.toString())}
 var ease by remember(f){mutableStateOf(f.lower.ease.toString())}
 var lower by remember(f){mutableStateOf(f.lower)}
 val dress=draft.dress
 val result=runCatching{if(dress)draft else draft.copy(lower=lower.copy(kind=kind,length=len.toFloat(),opening=width.toFloat(),ease=ease.toFloat()))}
 val colors=FittingSession.palette
 AlertDialog(onDismissRequest={open=false},title={Text("上下装搭配 · cm")},text={
 Column(Modifier.verticalScroll(rememberScrollState())){
 Text("上装款式、颜色与面料")
 Choices(Look.entries,draft.look,{it.title}){if(it!=draft.look)draft=if(it==Look.BEIGE)FittingSession.beige(draft.body) else if(it==f.look)f else FittingSession(f.body,it,lower=f.lower)}
 Choices(colors.values.toList(),draft.color,{colors.entries.first{e->e.value==it}.key}){draft=draft.copy(color=it)}
 Choices(Fabric.entries,draft.fabric,{it.label}){draft=draft.copy(fabric=it)}
 if(dress) Text("礼服为连身款，换回分体款可调整下装。") else {
 Text("下装 · "+kind.title)
 Choices(Bottom.entries,kind,{it.title}){if(kind!=it){kind=it;len=it.len.toString();width=it.width.toString()}}
 Choices(colors.values.toList(),lower.color,{colors.entries.first{e->e.value==it}.key}){lower=lower.copy(color=it)}
 Choices(Fabric.entries,lower.fabric,{it.label}){lower=lower.copy(fabric=it)}
 OutlinedTextField(len,{len=it},label={Text(if(kind.skirt)"裙长" else "裤长")},singleLine=true)
 OutlinedTextField(width,{width=it},label={Text(if(kind.skirt)"裙摆围" else "单腿裤脚围")},singleLine=true)
 OutlinedTextField(ease,{ease=it},label={Text("下装松量")},singleLine=true)
 if(result.isFailure)Text("长度 32–115，松量 0–20，"+if(kind.skirt)"裙摆 100–260" else "裤脚 30–87",color=MaterialTheme.colorScheme.error)
 }
 }
 },confirmButton={Button(onClick={apply(result.getOrThrow());open=false},enabled=result.isSuccess){Text("应用到试穿")}},
 dismissButton={TextButton({open=false}){Text("取消")}})
}
