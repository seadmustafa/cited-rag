<#macro emailLayout>
<html lang="${locale.language}" dir="${(ltr)?then('ltr','rtl')}">
<head><style>
  body { margin: 0; padding: 32px 16px; background: #64182a; font: 17px/1.5 'Segoe UI', Helvetica, Arial, sans-serif; color: #1d1316; }
  .sheet { max-width: 520px; margin: 0 auto; padding: 36px; background: #fff; }
  h1 { margin: 0 0 14px; font-size: 34px; line-height: 1.1; }
  .go { display: inline-block; padding: 14px 22px; background: #ffe03a; color: #1d1316; font-weight: 700; text-decoration: none; }
</style></head>
<body><div class="sheet"><#nested></div></body>
</html>
</#macro>
