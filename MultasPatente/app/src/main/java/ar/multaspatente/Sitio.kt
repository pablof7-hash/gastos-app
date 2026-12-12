package ar.multaspatente

/**
 * Los dos sitios oficiales. Cada uno tiene un script que completa el formulario y devuelve
 * un JSON con el estado de la página, y otro que envía la consulta una vez resuelto el captcha.
 * El captcha (Google reCAPTCHA) lo resuelve la persona: la app nunca lo evade.
 */
enum class Sitio(
    val corto: String,
    val nombre: String,
    val url: String,
    /** true si al enviar la página navega (formulario clásico); false si responde en el lugar (React). */
    val navegaAlEnviar: Boolean,
) {
    CABA(
        "CABA", "Ciudad de Buenos Aires",
        "https://buenosaires.gob.ar/licenciasdeconducir/consulta-de-infracciones/?actas=transito",
        true,
    ),
    PBA(
        "Provincia", "Provincia de Buenos Aires",
        "https://infraccionesba.gba.gob.ar/consulta-infraccion",
        false,
    );

    fun scriptEstado(patente: String): String = COMUN + when (this) {
        CABA -> """
(function(P){
 var d=document,r={listo:d.readyState=='complete',url:location.href};
 var f=d.getElementById('infracciones-form'); r.form=!!f;
 if(f){
  var rad=d.getElementById('edit-tipo-consulta-dominio');
  if(rad&&!rad.checked){
   var c=d.getElementById('radioDom'); if(c)c.click();
   rad.checked=true; var o=d.getElementById('edit-tipo-consulta-dni'); if(o)o.checked=false;
   var pd=d.getElementById('panel-dominio'),pc=d.getElementById('panel-documento');
   if(pd){pd.classList.remove('d-none');pd.classList.add('d-flex');}
   if(pc){pc.classList.add('d-none');pc.classList.remove('d-flex');}
  }
  var i=d.getElementById('edit-dominio'); if(i&&i.value!=P)i.value=P;
  r.llenado=!!(i&&i.value==P&&rad&&rad.checked);
  var g=d.querySelector('.g-recaptcha'); r.captchaVisible=!!(g&&g.querySelector('iframe'));
  try{r.token=!!(window.grecaptcha&&grecaptcha.getResponse())}catch(e){r.token=false}
  r.error=__pmTxt(d.querySelector('.alert-danger,.messages--error,.invalid-feedback,.error'));
 }
 r.texto=__pmTxt(d.querySelector('main')||d.body);
 r.limpio=!!d.querySelector('.libreDeuda-view')||__pmLimpio(r.texto);
 r.multas=false;
 return JSON.stringify(r);
})(${js(patente)})"""
        PBA -> """
(function(P){
 var d=document,r={listo:d.readyState=='complete',url:location.href};
 var i=d.getElementById('filtroDominio'); r.form=!!i;
 if(i&&i.value!=P){
  var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set; s.call(i,P);
  i.dispatchEvent(new Event('input',{bubbles:true})); i.dispatchEvent(new Event('change',{bubbles:true}));
 }
 r.llenado=!!(i&&i.value==P);
 var dom=d.getElementById('x-domain')||d.body;
 r.captchaVisible=!!dom.querySelector('iframe[src*="recaptcha"]');
 var t=false; for(var k=0;k<2;k++){try{if(window.grecaptcha&&grecaptcha.getResponse(k))t=true}catch(e){}} r.token=t;
 var lst=d.querySelector('.infractions-list');
 var err=dom.querySelector('.alert-danger');
 var dt=__pmTxt(dom);
 r.limpio=/no posee infracciones/i.test(dt);
 r.multas=!!lst;
 r.error=__pmTxt(err);
 r.texto=lst?__pmTxt(lst):(r.limpio?__pmTxt(dom.querySelector('.alert'))||'El dominio no posee infracciones':'');
 return JSON.stringify(r);
})(${js(patente)})"""
    }

    val scriptEnviar: String get() = when (this) {
        CABA -> "(function(){var f=document.getElementById('infracciones-form');if(!f)return 'no';var b=f.querySelector('button[type=submit]');if(b)b.click();else f.submit();return 'ok';})()"
        PBA -> "(function(){var b=document.querySelector('#x-domain #calltoaction')||document.getElementById('calltoaction');if(!b)return 'no';b.click();return 'ok';})()"
    }

    val scriptVerCaptcha: String get() = when (this) {
        CABA -> "(function(){var g=document.querySelector('.g-recaptcha');if(g)g.scrollIntoView({block:'center'});})()"
        PBA -> "(function(){var g=document.querySelector('#x-domain iframe[src*=\"recaptcha\"]')||document.getElementById('filtroDominio');if(g)g.scrollIntoView({block:'center'});})()"
    }

    val scriptVerResultado: String get() = when (this) {
        CABA -> "window.scrollTo(0,0)"
        PBA -> "(function(){var g=document.querySelector('.infractions-list')||document.querySelector('#x-domain .alert');if(g)g.scrollIntoView({block:'start'});})()"
    }

    private companion object {
        const val COMUN = """
function __pmTxt(el){return (el&&el.innerText||'').replace(/[ \t ]+/g,' ').replace(/\n\s*(\n\s*)+/g,'\n').trim();}
function __pmLimpio(t){return /no (posee|registra|tiene|se registran|se encontraron|existen|hay)[^.\n]{0,40}(infracci|acta|deuda)|libre de deuda|sin infracciones/i.test(t);}
"""
        fun js(s: String) = "'" + s.filter { it.isLetterOrDigit() } + "'"
    }
}

/** Resultado de una consulta, deducido del texto de la página. */
object Resumen {
    private val FIN = Regex("¿No estás de acuerdo|Términos y condiciones|Seguinos|Compartir en|Mapa del sitio|¿Te sirvió", RegexOption.IGNORE_CASE)
    private val PLATA = Regex("\\$\\s?\\d")

    /** Recorta encabezado y pie del sitio: empieza en la primera línea que menciona la patente o las infracciones. */
    fun recortar(texto: String, patente: String): String {
        val lineas = texto.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val ini = lineas.indexOfFirst { Patente.normalizar(it).contains(patente) }
            .takeIf { it >= 0 } ?: lineas.indexOfFirst { it.contains("infracci", true) || it.contains("acta", true) }.coerceAtLeast(0)
        val out = ArrayList<String>()
        for (l in lineas.drop(ini)) {
            if (FIN.containsMatchIn(l)) break
            if (out.lastOrNull() != l) out += l
            if (out.size >= 80) break
        }
        return out.joinToString("\n")
    }

    fun tieneMontos(texto: String) = PLATA.containsMatchIn(texto)
}
